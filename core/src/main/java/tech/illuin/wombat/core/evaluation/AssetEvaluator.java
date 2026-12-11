package tech.illuin.wombat.core.evaluation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.*;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.profile.RecordedProfilePeriod;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContext;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ProcessorPool;
import tech.illuin.wombat.core.module.WombatServices;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class AssetEvaluator implements AutoCloseable
{
    private final WombatContextProvider contextProvider;
    private final ProcessorPool<WombatActivityResolver> activityResolvers;
    private final ProcessorPool<WombatEvaluationResolver> impactResolvers;
    private final ProcessorPool<WombatEvaluationResolver> costResolvers;
    private final ProcessorPool<WombatProfileResolver> profileResolvers;
    private final VersionHistory versionHistory;
    private final EvaluatorVersions versions;
    private final ExecutorService executorService;

    private static final Logger logger = LoggerFactory.getLogger(AssetEvaluator.class);

    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services)
    {
        this(contextProvider, services, Executors.newVirtualThreadPerTaskExecutor());
    }

    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, ExecutorService executorService)
    {
        this(contextProvider, services, VersionHistory.CURRENT, executorService);
    }

    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, VersionHistory versionHistory)
    {
        this(contextProvider, services, versionHistory, Executors.newVirtualThreadPerTaskExecutor());
    }

    /**
     * The resolvers are given {@code services} bound to this evaluator's {@link tech.illuin.wombat.core.module.AssetVersions}:
     * they read the type and the configuration of the assets they resolve there.
     *
     * @param versionHistory the versions assets had over time, so that each part of a range is resolved and evaluated
     *                       with the profile and the configuration its asset had then
     */
    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, VersionHistory versionHistory, ExecutorService executorService)
    {
        this.versions = new EvaluatorVersions(versionHistory);
        /* A subclass delegating every call (e.g. a caching one) may be given none */
        WombatServices bound = services == null ? null : services.withVersions(this.versions);
        this.activityResolvers = new ProcessorPool<>("activity-resolver", bound);
        this.impactResolvers = new ProcessorPool<>("impact-resolver", bound);
        this.costResolvers = new ProcessorPool<>("cost-resolver", bound);
        this.profileResolvers = new ProcessorPool<>("profile-resolver", bound);
        this.contextProvider = contextProvider;
        this.versionHistory = versionHistory;
        this.executorService = executorService;
    }

    public AssetEvaluator registerActivityResolver(ModuleType type, ProcessorFactory<WombatActivityResolver> factory)
    {
        this.activityResolvers.register(type, factory);
        return this;
    }

    public AssetEvaluator registerCostResolver(ModuleType type, ProcessorFactory<WombatEvaluationResolver> factory)
    {
        this.costResolvers.register(type, factory);
        return this;
    }

    public AssetEvaluator registerImpactResolver(ModuleType type, ProcessorFactory<WombatEvaluationResolver> factory)
    {
        this.impactResolvers.register(type, factory);
        return this;
    }

    public AssetEvaluator registerProfileResolver(ModuleType type, ProcessorFactory<WombatProfileResolver> factory)
    {
        this.profileResolvers.register(type, factory);
        return this;
    }

    /**
     * Evaluates the assets of the context accepted by {@code filter} over {@code range}, also telling which could not be and why.
     */
    public EvaluationReport report(TimeRange range, AssetFilter filter) throws WombatEvaluationException
    {
        WombatContext context = this.contextProvider.provide();
        this.retain(context.assets().stream()
            .map(Asset::identity)
            .collect(Collectors.toSet())
        );

        Queue<AssetEvaluation> outputs = new ConcurrentLinkedQueue<>();
        Queue<AssetActivity> activities = new ConcurrentLinkedQueue<>();
        // A set, an asset failing alike for its impact and its cost, or for each of its activities
        Set<AssetEvaluationFailure> failures = ConcurrentHashMap.newKeySet();
        for (Environment environment : context.environments())
        {
            List<CompletableFuture<Void>> futures = environment.assets().stream()
                .filter(asset -> filter == null || filter.accepts(environment.id(), asset.identity().id()))
                .map(asset -> CompletableFuture.runAsync(() -> this.runEvaluation(asset, range, filter, outputs, activities, failures), this.executorService))
                .toList();

            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }
        return new EvaluationReport(
            List.copyOf(outputs),
            failures.stream()
                .sorted(Comparator.comparing((AssetEvaluationFailure failure) -> failure.assetIdentity().id()).thenComparing(AssetEvaluationFailure::reason))
                .toList(),
            List.copyOf(activities)
        );
    }

    /**
     * Infers the profile of {@code asset} as it is now, and tells how a host keeps it: meant for a host recording the
     * inferred profiles over time, see {@link VersionHistory#inferred(Asset, AssetVersion)}. The history is not read.
     * <p>
     * A failing factory or resolver throws unchecked exceptions, told as this asset's failure.
     *
     * @return the inferred profile as its profile-resolver records it; empty when no profile-resolver accepts the asset,
     *         its profile is declared rather than inferred, or the resolver records none
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public Optional<RecordedProfile> recordProfile(Asset asset) throws WombatEvaluationException
    {
        try {
            Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
            if (resolver.isEmpty())
                return Optional.empty();

            Instant now = Instant.now();
            TimeRange instant = TimeRange.between(now, now.plusMillis(1));
            List<ProfilePeriod> resolved = this.resolveProfile(asset, resolver.get(), AssetVersion.current(asset, instant));
            if (resolved == null || resolved.isEmpty())
                return Optional.empty();
            AssetProfile profile = profileAt(sorted(resolved), instant).profile();
            return profile instanceof InferredProfile ? resolver.get().record(profile) : Optional.empty();
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot infer the profile of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    /**
     * @return the profiles {@code resolver} infers for {@code asset} over {@code version}'s range, with the version bound
     *         while it does
     */
    private List<ProfilePeriod> resolveProfile(Asset asset, WombatProfileResolver resolver, AssetVersion version) throws WombatEvaluationException
    {
        try (EvaluatorVersions.Binding ignored = this.versions.bind(asset, List.of(version))) {
            return resolver.resolve(asset.identity(), ProfilePeriod.of(version.range(), version.profile()));
        }
    }

    /**
     * Discards the resolvers of the asset identified by {@code identity}, so they are built again on the next call.
     * <p>
     * Meant to be called when an asset's settings changed: its resolvers are otherwise kept for as long as the asset is
     * in the context.
     */
    public void refresh(AssetIdentity identity)
    {
        this.activityResolvers.invalidate(identity);
        this.impactResolvers.invalidate(identity);
        this.costResolvers.invalidate(identity);
        this.profileResolvers.invalidate(identity);
    }

    private void retain(Set<AssetIdentity> identities)
    {
        this.versions.retain(identities);
        this.activityResolvers.retain(identities);
        this.impactResolvers.retain(identities);
        this.costResolvers.retain(identities);
        this.profileResolvers.retain(identities);
    }

    private void runEvaluation(
        Asset asset,
        TimeRange range,
        AssetFilter filter,
        Queue<AssetEvaluation> outputs,
        Queue<AssetActivity> activities,
        Set<AssetEvaluationFailure> failures
    ) {
        try {
            this.runEvaluation(asset, this.versions(asset, range), filter, outputs, activities, failures);
        }
        catch (WombatActivityException | WombatEvaluationException e) {
           logger.error("An error occurred while evaluating asset {}", asset.identity(), e);
           failures.add(new AssetEvaluationFailure(asset.identity(), e.getMessage()));
        }
    }

    /**
     * Every version's activity is resolved before any is evaluated: one failing fails the asset, with no evaluation left
     * running. The versions stay bound until the last evaluation ends, as the resolvers read them.
     */
    private void runEvaluation(
        Asset asset,
        List<AssetVersion> versions,
        AssetFilter filter,
        Queue<AssetEvaluation> outputs,
        Queue<AssetActivity> activities,
        Set<AssetEvaluationFailure> failures
    ) throws WombatActivityException {
        try (EvaluatorVersions.Binding ignored = this.versions.bind(asset, versions)) {
            Map<AssetVersion, List<ActivityData>> resolved = new LinkedHashMap<>();
            for (AssetVersion version : versions)
            {
                Optional<AssetActivity> activity = this.resolveActivity(asset, version.profile(), version.range(), filter);
                activity.ifPresent(found -> resolved.put(version, found.activity()));
            }
            if (resolved.isEmpty())
                return;
            activities.add(new AssetActivity(asset.identity(), resolved.values().stream().flatMap(List::stream).toList()));

            List<CompletableFuture<Void>> futures = resolved.entrySet().stream()
                .flatMap(entry -> this.evaluate(asset, entry.getKey(), entry.getValue(), outputs, failures).stream())
                .toList();
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }
    }

    /**
     * Evaluates the activity the asset had over a version, each bucket with the profile it was evaluated with then: the
     * profile declared, or each of those inferred from it over the version.
     */
    private List<CompletableFuture<Void>> evaluate(
        Asset asset,
        AssetVersion version,
        List<ActivityData> activity,
        Queue<AssetEvaluation> outputs,
        Set<AssetEvaluationFailure> failures
    ) {
        Optional<List<ProfilePeriod>> effective = this.effectivePeriods(asset, version, failures);
        return effective.map(profilePeriods -> activity.stream()
            .flatMap(data -> {
                AssetProfile profile = profileAt(profilePeriods, data.range()).profile();
                return Stream.of(
                    this.runAsync(asset, () -> this.impact(asset, profile, data), outputs, failures),
                    this.runAsync(asset, () -> this.cost(asset, profile, data), outputs, failures)
                );
            })
            .toList()).orElseGet(List::of);

    }

    /**
     * Unchecked exceptions are caught too, as they would otherwise fail every asset's evaluation instead of this one's.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private CompletableFuture<Void> runAsync(Asset asset, EvaluationCall call, Queue<AssetEvaluation> outputs, Set<AssetEvaluationFailure> failures)
    {
        return CompletableFuture.runAsync(() -> {
            try {
                call.run().ifPresent(outputs::add);
            }
            catch (WombatEvaluationException | RuntimeException e) {
                logger.error("An error occurred while evaluating asset {}", asset.identity(), e);
                failures.add(new AssetEvaluationFailure(asset.identity(), e.getMessage()));
            }
        }, this.executorService);
    }

    /**
     * Resolves the activity of {@code asset} as given, with {@code profile} and its current configuration: meant for a
     * host evaluating an asset outside of its context, e.g. a simulated one.
     *
     * @param profile the profile {@code asset} declared over {@code range}
     */
    public Optional<AssetActivity> computeActivity(Asset asset, AssetProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        try (EvaluatorVersions.Binding ignored = this.versions.bind(asset, List.of(AssetVersion.of(range, profile, asset.configuration())))) {
            return this.resolveActivity(asset, profile, range, filter);
        }
    }

    private Optional<AssetActivity> resolveActivity(Asset asset, AssetProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        Optional<WombatActivityResolver> resolver = this.activityResolvers.get(asset);

        if (resolver.isEmpty())
        {
            logger.debug("Skipping asset {}: no activity resolver accepts asset-type {}", asset.identity(), asset.type());
            return Optional.empty();
        }
        return resolver.get().resolve(asset.identity(), profile, range, filter);
    }

    /**
     * Evaluates the impact of {@code activity} with the profile {@code asset}, as given with its current configuration,
     * is evaluated with over its range: the one {@code declared}, or the one inferred from it active at the middle of
     * the range.
     *
     * @param declared the profile {@code asset} declared over the activity's range
     */
    public Optional<AssetEvaluation> computeImpact(Asset asset, AssetProfile declared, ActivityData activity) throws WombatEvaluationException
    {
        AssetVersion version = AssetVersion.of(activity.range(), declared, asset.configuration());
        try (EvaluatorVersions.Binding ignored = this.versions.bind(asset, List.of(version))) {
            return this.impact(asset, this.effectiveProfile(asset, version), activity);
        }
    }

    /**
     * Evaluates the cost of {@code activity} with the profile {@code asset}, as given with its current configuration,
     * is evaluated with over its range: the one {@code declared}, or the one inferred from it active at the middle of
     * the range.
     *
     * @param declared the profile {@code asset} declared over the activity's range
     */
    public Optional<AssetEvaluation> computeCost(Asset asset, AssetProfile declared, ActivityData activity) throws WombatEvaluationException
    {
        AssetVersion version = AssetVersion.of(activity.range(), declared, asset.configuration());
        try (EvaluatorVersions.Binding ignored = this.versions.bind(asset, List.of(version))) {
            return this.cost(asset, this.effectiveProfile(asset, version), activity);
        }
    }

    /**
     * @return the profile the asset is evaluated with over {@code version}'s range: the declared one, or the one inferred
     *         from it active at the middle of the range
     */
    private AssetProfile effectiveProfile(Asset asset, AssetVersion version) throws WombatEvaluationException
    {
        Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
        if (resolver.isEmpty())
            return version.profile();
        return profileAt(this.effectivePeriods(asset, resolver, version), version.range()).profile();
    }

    /**
     * @param profile the profile, declared or inferred, {@code asset} is evaluated with over the activity's range
     */
    private Optional<AssetEvaluation> impact(Asset asset, AssetProfile profile, ActivityData activity) throws WombatEvaluationException
    {
        Optional<AssetEvaluation> evaluation = this.computeEvaluation("impact", this.impactResolvers, asset, profile, activity);
        if (evaluation.orElse(null) instanceof AssetImpact impact && profile instanceof InferredProfile inferred)
            return Optional.of(impact.withProfileOrigin(inferred.origin(), inferred.warnings()));
        return evaluation;
    }

    /**
     * @param profile the profile, declared or inferred, {@code asset} is evaluated with over the activity's range
     */
    private Optional<AssetEvaluation> cost(Asset asset, AssetProfile profile, ActivityData activity) throws WombatEvaluationException
    {
        return this.computeEvaluation("cost", this.costResolvers, asset, profile, activity);
    }

    /**
     * The versions {@code asset} had over {@code range}, aligned on its buckets: a bucket a change of version falls into
     * takes the version active at its middle, so that each version's range is a whole number of buckets the resolvers
     * can be handed as is.
     * <p>
     * A failing history throws unchecked exceptions, which would fail every asset's evaluation instead of this one's.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private List<AssetVersion> versions(Asset asset, TimeRange range) throws WombatEvaluationException
    {
        try {
            List<AssetVersion> versions = this.versionHistory.versions(asset, range);
            if (versions == null || versions.isEmpty())
                return List.of(AssetVersion.current(asset, range));
            if (versions.size() == 1)
                return List.of(versions.getFirst().over(range));
            return align(versions, range);
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot read the version history of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Consecutive buckets with the same profile and configuration are kept together, so that the resolvers are called
     * once per version that matters rather than once per change of history (e.g. an edit of the asset's name).
     */
    private static List<AssetVersion> align(List<AssetVersion> versions, TimeRange range)
    {
        List<AssetVersion> sorted = EvaluatorVersions.sorted(versions);
        List<AssetVersion> aligned = new ArrayList<>();
        Instant segmentStart = null;
        Instant segmentEnd = null;
        AssetVersion segmentVersion = null;
        for (TimeRange bucket : range.split())
        {
            AssetVersion version = EvaluatorVersions.versionAt(sorted, bucket);
            if (segmentStart != null && !version.sameAs(segmentVersion))
            {
                aligned.add(segmentVersion.over(new TimeRange(segmentStart, segmentEnd, range.resolution())));
                segmentStart = null;
            }
            if (segmentStart == null)
            {
                segmentStart = bucket.start();
                segmentVersion = version;
            }
            segmentEnd = bucket.end();
        }
        aligned.add(segmentVersion.over(new TimeRange(segmentStart, segmentEnd, range.resolution())));
        return aligned;
    }

    /**
     * @return the period active at the middle of {@code bucket}: the last one starting at or before it, the first one
     *         when none does
     */
    private static ProfilePeriod profileAt(List<ProfilePeriod> sorted, TimeRange bucket)
    {
        ProfilePeriod active = sorted.getFirst();
        if (sorted.size() == 1)
            return active;

        Instant middle = bucket.start().plus(Duration.between(bucket.start(), bucket.end()).dividedBy(2));
        for (ProfilePeriod period : sorted)
        {
            if (period.range().start().isAfter(middle))
                break;
            active = period;
        }
        return active;
    }

    private static List<ProfilePeriod> sorted(List<ProfilePeriod> periods)
    {
        return periods.stream()
            .sorted(Comparator.comparing((ProfilePeriod period) -> period.range().start()))
            .toList();
    }

    /**
     * A failing factory throws unchecked exceptions, which would fail every asset's evaluation instead of this one's.
     *
     * @return the profiles the asset is evaluated with over {@code version}'s range, as {@link #effectivePeriods(Asset,
     *         Optional, AssetVersion)} tells; empty when they cannot be resolved, which is told in {@code failures}
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<List<ProfilePeriod>> effectivePeriods(Asset asset, AssetVersion version, Set<AssetEvaluationFailure> failures)
    {
        try {
            return Optional.of(this.effectivePeriods(asset, this.profileResolvers.get(asset), version));
        }
        catch (WombatEvaluationException | RuntimeException e) {
            logger.error("Cannot resolve the profile of asset {}", asset.identity(), e);
            String reason = e instanceof WombatEvaluationException ? e.getMessage() : "Cannot resolve the profile of asset " + asset.identity().id() + ": " + e.getMessage();
            failures.add(new AssetEvaluationFailure(asset.identity(), reason));
            return Optional.empty();
        }
    }

    /**
     * A failing resolver throws unchecked exceptions, which would fail every asset's evaluation instead of this one's.
     *
     * @param resolver the profile-resolver accepting the asset, if any
     * @return the profiles the asset is evaluated with over {@code version}'s range, sorted: those the history recorded
     *         as inferred, read back by {@code resolver}, else those it infers now; the declared one when there is no
     *         resolver, or it tells none
     * @throws WombatEvaluationException when they cannot be resolved
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private List<ProfilePeriod> effectivePeriods(Asset asset, Optional<WombatProfileResolver> resolver, AssetVersion version) throws WombatEvaluationException
    {
        try {
            ProfilePeriod declared = ProfilePeriod.of(version.range(), version.profile());
            if (resolver.isEmpty())
                return List.of(declared);

            Optional<List<ProfilePeriod>> recorded = this.restoreProfiles(asset, resolver.get(), version);
            List<ProfilePeriod> resolved = recorded.isPresent() ? recorded.get() : resolver.get().resolve(asset.identity(), declared);
            return resolved == null || resolved.isEmpty() ? List.of(declared) : sorted(resolved);
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot resolve the profile of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    /**
     * @return the profiles the history recorded as inferred over {@code version}, read back by {@code resolver}; empty
     *         when none was recorded, or one cannot be read back: they are inferred as they are now then
     */
    private Optional<List<ProfilePeriod>> restoreProfiles(Asset asset, WombatProfileResolver resolver, AssetVersion version)
    {
        List<RecordedProfilePeriod> recorded = this.versionHistory.inferred(asset, version);
        if (recorded == null || recorded.isEmpty())
            return Optional.empty();

        List<ProfilePeriod> restored = new ArrayList<>();
        for (RecordedProfilePeriod period : recorded)
        {
            Optional<AssetProfile> profile = resolver.restore(period.profile());
            if (profile.isEmpty())
            {
                logger.warn("Cannot read back a profile recorded for asset {} in format {}, inferring it as it is now", asset.identity(), period.profile().format());
                return Optional.empty();
            }
            restored.add(ProfilePeriod.of(period.range(), profile.get()));
        }
        return Optional.of(restored);
    }

    @Override
    public void close()
    {
        this.executorService.close();
        this.activityResolvers.close();
        this.impactResolvers.close();
        this.costResolvers.close();
        this.profileResolvers.close();
    }

    private Optional<AssetEvaluation> computeEvaluation(
        String kind,
        ProcessorPool<WombatEvaluationResolver> resolvers,
        Asset asset,
        AssetProfile profile,
        ActivityData activity
    ) throws WombatEvaluationException
    {
        Optional<WombatEvaluationResolver> resolver = resolvers.get(asset);

        if (resolver.isEmpty() && !resolvers.supports(asset))
        {
            logger.debug("Skipping {} of asset {}: no {}-resolver registered for asset-type {}", kind, asset.identity().id(), kind, asset.type().name());
            return Optional.empty();
        }
        if (resolver.isEmpty())
        {
            logger.warn(
                "Skipping {} of asset {}: no {}-resolver accepts asset-type {}",
                kind,
                asset.identity().id(),
                kind,
                asset.type().name()
            );
            return Optional.empty();
        }
        if (!resolver.get().acceptProfile(profile))
        {
            throw new WombatEvaluationException(
                "Cannot evaluate the " + kind + " of asset " + asset.identity().id() + " over " + activity.range().start() + "/" + activity.range().end()
                + ": its " + kind + "-resolver does not accept profile " + (profile == null ? "null" : profile.getClass().getSimpleName())
            );
        }
        return Optional.of(resolver.get().resolve(asset.identity(), profile, activity));
    }

    @FunctionalInterface
    private interface EvaluationCall
    {
        Optional<AssetEvaluation> run() throws WombatEvaluationException;
    }
}
