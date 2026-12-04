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
import tech.illuin.wombat.core.asset.PatchableAsset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.context.ProfileHistory;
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
    private final ProfileHistory profileHistory;
    private final ExecutorService executorService;

    private static final Logger logger = LoggerFactory.getLogger(AssetEvaluator.class);

    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services)
    {
        this(contextProvider, services, Executors.newVirtualThreadPerTaskExecutor());
    }

    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, ExecutorService executorService)
    {
        this(contextProvider, services, ProfileHistory.CURRENT, executorService);
    }

    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, ProfileHistory profileHistory)
    {
        this(contextProvider, services, profileHistory, Executors.newVirtualThreadPerTaskExecutor());
    }

    /**
     * @param profileHistory the profiles assets declared over time, so that each part of a range is evaluated with the
     *                       profile its asset had then
     */
    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, ProfileHistory profileHistory, ExecutorService executorService)
    {
        this.activityResolvers = new ProcessorPool<>("activity-resolver", services);
        this.impactResolvers = new ProcessorPool<>("impact-resolver", services);
        this.costResolvers = new ProcessorPool<>("cost-resolver", services);
        this.profileResolvers = new ProcessorPool<>("profile-resolver", services);
        this.contextProvider = contextProvider;
        this.profileHistory = profileHistory;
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
     * Infers the profile of {@code asset} as it is now, from its current declared profile, without reading the history:
     * meant for a host recording the inferred profiles over time, see {@link ProfileHistory#inferred(Asset, ProfilePeriod)}.
     * <p>
     * A failing factory or resolver throws unchecked exceptions, told as this asset's failure.
     *
     * @return the profile its profile-resolver infers now, its declared profile when there is nothing to infer from;
     *         empty when no profile-resolver accepts the asset
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public Optional<AssetProfile> inferProfile(Asset asset) throws WombatEvaluationException
    {
        try {
            Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
            if (resolver.isEmpty())
                return Optional.empty();

            Instant now = Instant.now();
            TimeRange instant = TimeRange.between(now, now.plusMillis(1));
            List<ProfilePeriod> resolved = resolver.get().resolve(asset, ProfilePeriod.of(instant, asset.profile()));
            if (resolved == null || resolved.isEmpty())
                return Optional.of(asset.profile());
            return Optional.of(profileAt(sorted(resolved), instant).profile());
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot infer the profile of asset " + asset.identity().id() + ": " + e.getMessage(), e);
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
            /* Every period's activity is resolved before any is evaluated: one failing fails the asset, with no evaluation left running */
            Map<ProfilePeriod, List<ActivityData>> resolved = new LinkedHashMap<>();
            for (ProfilePeriod declared : this.declaredPeriods(asset, range))
            {
                Optional<AssetActivity> activity = this.computeActivity(asset, declared.profile(), declared.range(), filter);
                activity.ifPresent(found -> resolved.put(declared, found.activity()));
            }
            if (resolved.isEmpty())
                return;
            activities.add(new AssetActivity(asset.identity(), resolved.values().stream().flatMap(List::stream).toList()));

            List<CompletableFuture<Void>> futures = resolved.entrySet().stream()
                .flatMap(entry -> this.evaluate(asset, entry.getKey(), entry.getValue(), outputs, failures).stream())
                .toList();
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }
        catch (WombatActivityException | WombatEvaluationException e) {
           logger.error("An error occurred while evaluating asset {}", asset.identity(), e);
           failures.add(new AssetEvaluationFailure(asset.identity(), e.getMessage()));
        }
    }

    /**
     * Evaluates the activity the asset had over a period it declared one profile, each bucket with the profile it was
     * evaluated with then: the profile declared, or each of those inferred from it over the period.
     */
    private List<CompletableFuture<Void>> evaluate(
        Asset asset,
        ProfilePeriod declared,
        List<ActivityData> activity,
        Queue<AssetEvaluation> outputs,
        Set<AssetEvaluationFailure> failures
    ) {
        Optional<EffectivePeriods> effective = this.effectivePeriods(asset, declared, failures);
        if (effective.isEmpty())
            return List.of();

        return activity.stream()
            .flatMap(data -> {
                ProfilePeriod period = profileAt(effective.get().periods(), data.range());
                Asset evaluated = effective.get().assets().get(period);
                return Stream.of(
                    this.runAsync(asset, () -> this.impact(evaluated, period.profile(), data), outputs, failures),
                    this.runAsync(asset, () -> this.cost(evaluated, period.profile(), data), outputs, failures)
                );
            })
            .toList();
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
     * @param profile the profile {@code asset} declared over {@code range}
     */
    public Optional<AssetActivity> computeActivity(Asset asset, AssetProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        Optional<WombatActivityResolver> resolver = this.activityResolvers.get(asset);

        if (resolver.isEmpty())
        {
            logger.debug("Skipping asset {}: no activity resolver accepts asset-type {}", asset.identity(), asset.type());
            return Optional.empty();
        }
        return resolver.get().resolve(asset, profile, range, filter);
    }

    /**
     * Evaluates the impact of {@code activity} with the profile {@code asset} is evaluated with over its range: the one
     * {@code declared}, or the one inferred from it active at the middle of the range.
     *
     * @param declared the profile {@code asset} declared over the activity's range
     */
    public Optional<AssetEvaluation> computeImpact(Asset asset, AssetProfile declared, ActivityData activity) throws WombatEvaluationException
    {
        Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
        if (resolver.isEmpty() && !(declared instanceof InferableProfile))
            return this.impact(asset, declared, activity);

        EffectivePeriods effective = this.effectivePeriods(asset, resolver, ProfilePeriod.of(activity.range(), declared));
        ProfilePeriod period = profileAt(effective.periods(), activity.range());
        return this.impact(effective.assets().get(period), period.profile(), activity);
    }

    /**
     * Evaluates the cost of {@code activity} with the profile {@code asset} is evaluated with over its range: the one
     * {@code declared}, or the one inferred from it active at the middle of the range.
     *
     * @param declared the profile {@code asset} declared over the activity's range
     */
    public Optional<AssetEvaluation> computeCost(Asset asset, AssetProfile declared, ActivityData activity) throws WombatEvaluationException
    {
        Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
        if (resolver.isEmpty() && !(declared instanceof InferableProfile))
            return this.cost(asset, declared, activity);

        EffectivePeriods effective = this.effectivePeriods(asset, resolver, ProfilePeriod.of(activity.range(), declared));
        ProfilePeriod period = profileAt(effective.periods(), activity.range());
        return this.cost(effective.assets().get(period), period.profile(), activity);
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
     * The periods over which {@code asset} declared each of its profiles over {@code range}, aligned on its buckets:
     * a bucket a change of profile falls into takes the profile active at its middle, so that each period's range is
     * a whole number of buckets the resolvers can be handed as is.
     * <p>
     * A failing history throws unchecked exceptions, which would fail every asset's evaluation instead of this one's.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private List<ProfilePeriod> declaredPeriods(Asset asset, TimeRange range) throws WombatEvaluationException
    {
        try {
            List<ProfilePeriod> periods = this.profileHistory.periods(asset, range);
            if (periods == null || periods.isEmpty())
                return List.of(ProfilePeriod.of(range, asset.profile()));
            if (periods.size() == 1)
                return List.of(ProfilePeriod.of(range, periods.getFirst().profile()));
            return align(periods, range);
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot read the profile history of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Consecutive buckets with equal profiles are kept together, so that the resolvers are called once per profile
     * rather than once per change of history (e.g. an edit of the asset's name).
     */
    private static List<ProfilePeriod> align(List<ProfilePeriod> periods, TimeRange range)
    {
        List<ProfilePeriod> sorted = sorted(periods);
        List<ProfilePeriod> aligned = new ArrayList<>();
        Instant segmentStart = null;
        Instant segmentEnd = null;
        AssetProfile segmentProfile = null;
        for (TimeRange bucket : range.split())
        {
            AssetProfile profile = profileAt(sorted, bucket).profile();
            if (segmentStart != null && !Objects.equals(profile, segmentProfile))
            {
                aligned.add(ProfilePeriod.of(new TimeRange(segmentStart, segmentEnd, range.resolution()), segmentProfile));
                segmentStart = null;
            }
            if (segmentStart == null)
            {
                segmentStart = bucket.start();
                segmentProfile = profile;
            }
            segmentEnd = bucket.end();
        }
        aligned.add(ProfilePeriod.of(new TimeRange(segmentStart, segmentEnd, range.resolution()), segmentProfile));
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
     * @return the profiles the asset is evaluated with over {@code declared}'s range, as {@link #effectivePeriods(Asset,
     *         Optional, ProfilePeriod)} tells; empty when they cannot be resolved, which is told in {@code failures}
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<EffectivePeriods> effectivePeriods(Asset asset, ProfilePeriod declared, Set<AssetEvaluationFailure> failures)
    {
        try {
            return Optional.of(this.effectivePeriods(asset, this.profileResolvers.get(asset), declared));
        }
        catch (WombatEvaluationException | RuntimeException e) {
            logger.error("Cannot resolve the profile of asset {}", asset.identity(), e);
            String reason = e instanceof WombatEvaluationException ? e.getMessage() : "Cannot resolve the profile of asset " + asset.identity().id() + ": " + e.getMessage();
            failures.add(new AssetEvaluationFailure(asset.identity(), reason));
            return Optional.empty();
        }
    }

    /**
     * The history is read for a declared profile left to infer even when no profile-resolver accepts the asset: one only
     * serves assets whose current profile is left to infer, while the asset may have declared another one since.
     * <p>
     * A failing resolver throws unchecked exceptions, which would fail every asset's evaluation instead of this one's.
     *
     * @param resolver the profile-resolver accepting the asset, if any
     * @return the profiles the asset is evaluated with over {@code declared}'s range, sorted, each with the asset to
     *         evaluate with it: those the history recorded as inferred, else those {@code resolver} tells, each with the
     *         asset patched with it; {@code declared} and the asset as is when there is neither, or {@code resolver}
     *         tells none
     * @throws WombatEvaluationException when they cannot be resolved, or the asset cannot take one of them
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private EffectivePeriods effectivePeriods(Asset asset, Optional<WombatProfileResolver> resolver, ProfilePeriod declared) throws WombatEvaluationException
    {
        try {
            boolean inferable = resolver.isPresent() || declared.profile() instanceof InferableProfile;
            List<ProfilePeriod> recorded = inferable ? this.profileHistory.inferred(asset, declared) : null;
            boolean hasRecorded = recorded != null && !recorded.isEmpty();
            if (!hasRecorded && resolver.isEmpty())
                return new EffectivePeriods(List.of(declared), Map.of(declared, asset));

            List<ProfilePeriod> resolved = hasRecorded ? recorded : resolver.get().resolve(asset, declared);
            List<ProfilePeriod> periods = resolved == null || resolved.isEmpty() ? List.of(declared) : sorted(resolved);
            Map<ProfilePeriod, Asset> assets = new IdentityHashMap<>();
            for (ProfilePeriod period : periods)
                assets.put(period, withProfile(asset, period.profile()));
            return new EffectivePeriods(periods, assets);
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot resolve the profile of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    /**
     * A profile resolved for an asset that cannot take it fails the asset, rather than leaving it evaluated as declared
     * under the origin of the resolved one.
     *
     * @return {@code asset} with the {@code resolved} profile
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private static Asset withProfile(Asset asset, AssetProfile resolved) throws WombatEvaluationException
    {
        try {
            if (!(asset instanceof PatchableAsset patchable))
                throw new WombatEvaluationException("Asset-type " + asset.type().name() + " cannot have its profile replaced by a resolved one");
            return patchable.withProfile(resolved);
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot evaluate asset " + asset.identity().id() + " with its resolved profile: " + e.getMessage(), e);
        }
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
        return Optional.of(resolver.get().resolve(asset, profile, activity));
    }

    /**
     * @param periods the profiles an asset is evaluated with over a period it declared one, sorted
     * @param assets  for each of {@code periods}, by identity, the asset to evaluate with it
     */
    private record EffectivePeriods(List<ProfilePeriod> periods, Map<ProfilePeriod, Asset> assets) {}

    @FunctionalInterface
    private interface EvaluationCall
    {
        Optional<AssetEvaluation> run() throws WombatEvaluationException;
    }
}
