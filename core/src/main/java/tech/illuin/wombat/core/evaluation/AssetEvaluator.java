package tech.illuin.wombat.core.evaluation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedServerProfile;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContext;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ProcessorPool;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatServices;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

public class AssetEvaluator implements AutoCloseable
{
    private final WombatContextProvider contextProvider;
    private final ProcessorPool<WombatActivityResolver> activityResolvers;
    private final ProcessorPool<WombatEvaluationResolver> impactResolvers;
    private final ProcessorPool<WombatEvaluationResolver> costResolvers;
    private final ProcessorPool<WombatProfileResolver> profileResolvers;
    private final VersionHistory versionHistory;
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
     * @param versionHistory what assets declared over time, so that each part of a range is resolved and evaluated with
     *                       the profile and the settings its asset had then
     */
    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, VersionHistory versionHistory, ExecutorService executorService)
    {
        this.contextProvider = contextProvider;
        this.activityResolvers = new ProcessorPool<>("activity-resolver", services);
        this.impactResolvers = new ProcessorPool<>("impact-resolver", services);
        this.costResolvers = new ProcessorPool<>("cost-resolver", services);
        this.profileResolvers = new ProcessorPool<>("profile-resolver", services);
        this.versionHistory = Objects.requireNonNullElse(versionHistory, VersionHistory.CURRENT);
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
        // A set, an asset failing alike for its impact and its cost, or for each of its buckets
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
     * Infers the profile of {@code asset} as it is now, in the neutral form a host records over time and hands back
     * through {@link VersionHistory#inferred(Asset, TimeRange)}. The history is not read.
     * <p>
     * A failing factory or resolver throws unchecked exceptions, told as this asset's failure.
     *
     * @return empty when no profile-resolver accepts the asset, or its profile is declared rather than inferred
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public Optional<RecordedServerProfile> recordProfile(Asset asset) throws WombatEvaluationException
    {
        try {
            Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
            if (resolver.isEmpty())
                return Optional.empty();
            return RecordedServerProfile.of(resolver.get().resolve(asset.identity(), asset.profile(), asset.settings()));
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

    /**
     * Resolves the activity of {@code asset} as given, with {@code profile} and its current settings: meant for a host
     * evaluating an asset outside of its context, e.g. a simulated one.
     *
     * @param profile the profile {@code asset} declared over {@code range}
     */
    public Optional<AssetActivity> computeActivity(Asset asset, AssetProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        return this.resolveActivity(asset, Versioned.of(profile), Versioned.of(asset.settings()), range, filter);
    }

    /**
     * Evaluates the impact of {@code activity} with the profile {@code asset}, as given with its current settings, is
     * evaluated with: the one {@code declared}, or the one inferred from it now.
     *
     * @param declared the profile {@code asset} declared over the activity's range
     */
    public Optional<AssetEvaluation> computeImpact(Asset asset, AssetProfile declared, ActivityData activity) throws WombatEvaluationException
    {
        return this.impact(asset, this.inferNow(asset, declared, asset.settings()), asset.settings(), activity);
    }

    /**
     * Evaluates the cost of {@code activity} with the profile {@code asset}, as given with its current settings, is
     * evaluated with: the one {@code declared}, or the one inferred from it now.
     *
     * @param declared the profile {@code asset} declared over the activity's range
     */
    public Optional<AssetEvaluation> computeCost(Asset asset, AssetProfile declared, ActivityData activity) throws WombatEvaluationException
    {
        return this.cost(asset, this.inferNow(asset, declared, asset.settings()), asset.settings(), activity);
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

    private void retain(Set<AssetIdentity> identities)
    {
        this.activityResolvers.retain(identities);
        this.impactResolvers.retain(identities);
        this.costResolvers.retain(identities);
        this.profileResolvers.retain(identities);
    }

    /**
     * Resolves the activity in one call, then evaluates each bucket with the profile and the settings the asset had
     * over it: the impacts and costs of the buckets run in parallel.
     */
    private void runEvaluation(
        Asset asset,
        TimeRange range,
        AssetFilter filter,
        Queue<AssetEvaluation> outputs,
        Queue<AssetActivity> activities,
        Set<AssetEvaluationFailure> failures
    ) {
        try {
            Timelines timelines = this.timelines(asset, range);
            Optional<AssetActivity> activity = this.resolveActivity(asset, timelines.profile(), timelines.settings(), range, filter);
            if (activity.isEmpty())
                return;
            activities.add(activity.get());

            EffectiveProfiles effective = new EffectiveProfiles(asset, timelines, failures);
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (ActivityData data : activity.get().activity())
            {
                Optional<AssetProfile> profile = effective.at(data.range());
                if (profile.isEmpty())
                    continue;
                Settings settings = timelines.settings().at(data.range());
                futures.add(this.runAsync(asset, () -> this.impact(asset, profile.get(), settings, data), outputs, failures));
                futures.add(this.runAsync(asset, () -> this.cost(asset, profile.get(), settings, data), outputs, failures));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }
        catch (WombatActivityException | WombatEvaluationException e) {
           logger.error("An error occurred while evaluating asset {}", asset.identity(), e);
           failures.add(new AssetEvaluationFailure(asset.identity(), e.getMessage()));
        }
    }

    /**
     * A failing history or factory throws unchecked exceptions, which would fail every asset's evaluation instead of this
     * one's.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Timelines timelines(Asset asset, TimeRange range) throws WombatEvaluationException
    {
        boolean inferable;
        try {
            inferable = this.profileResolvers.get(asset).isPresent();
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot resolve the profile of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
        try {
            return new Timelines(
                this.versionHistory.profiles(asset, range),
                this.versionHistory.settings(asset, range),
                inferable ? this.versionHistory.inferred(asset, range) : Versioned.of(Optional.empty()),
                inferable
            );
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot read the history of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    private Optional<AssetActivity> resolveActivity(
        Asset asset,
        Versioned<AssetProfile> profile,
        Versioned<Settings> settings,
        TimeRange range,
        AssetFilter filter
    ) throws WombatActivityException {
        Optional<WombatActivityResolver> resolver = this.activityResolvers.get(asset);

        if (resolver.isEmpty())
        {
            logger.debug("Skipping asset {}: no activity resolver accepts asset-type {}", asset.identity(), asset.type());
            return Optional.empty();
        }
        return resolver.get().resolve(asset.identity(), profile, settings, range, filter);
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
     * A failing resolver throws unchecked exceptions, which would fail every asset's evaluation instead of this one's.
     *
     * @return the profile the profile-resolver accepting {@code asset} infers now from {@code declared}; {@code declared}
     *         when there is no such resolver, or it tells none
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private AssetProfile inferNow(Asset asset, AssetProfile declared, Settings settings) throws WombatEvaluationException
    {
        try {
            Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
            if (resolver.isEmpty())
                return declared;
            AssetProfile inferred = resolver.get().resolve(asset.identity(), declared, settings);
            return inferred == null ? declared : inferred;
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot resolve the profile of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    /**
     * @param profile the profile, declared or inferred, {@code asset} is evaluated with over the activity's range
     */
    private Optional<AssetEvaluation> impact(Asset asset, AssetProfile profile, Settings settings, ActivityData activity) throws WombatEvaluationException
    {
        Optional<AssetEvaluation> evaluation = this.computeEvaluation("impact", this.impactResolvers, asset, profile, settings, activity);
        if (evaluation.orElse(null) instanceof AssetImpact impact && profile instanceof InferredProfile inferred)
            return Optional.of(impact.withProfileOrigin(inferred.origin(), inferred.warnings()));
        return evaluation;
    }

    /**
     * @param profile the profile, declared or inferred, {@code asset} is evaluated with over the activity's range
     */
    private Optional<AssetEvaluation> cost(Asset asset, AssetProfile profile, Settings settings, ActivityData activity) throws WombatEvaluationException
    {
        return this.computeEvaluation("cost", this.costResolvers, asset, profile, settings, activity);
    }

    private Optional<AssetEvaluation> computeEvaluation(
        String kind,
        ProcessorPool<WombatEvaluationResolver> resolvers,
        Asset asset,
        AssetProfile profile,
        Settings settings,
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
        return Optional.of(resolver.get().resolve(asset.identity(), profile, settings, activity));
    }

    /**
     * What {@code asset} declared over the range being evaluated, and the profiles inferred from it when a profile-resolver
     * accepts it.
     */
    private record Timelines(
        Versioned<AssetProfile> profile,
        Versioned<Settings> settings,
        Versioned<Optional<AssetProfile>> inferred,
        boolean inferable
    ) {}

    /**
     * The profile each bucket is evaluated with: the declared one when no profile-resolver accepts the asset; else the
     * one the history recorded as inferred then; else the one inferred now, once per declared profile and settings. A
     * profile that cannot be inferred is told once in the failures, and the buckets needing it are not evaluated.
     */
    private final class EffectiveProfiles
    {
        private final Asset asset;
        private final Timelines timelines;
        private final Set<AssetEvaluationFailure> failures;
        private final Map<Declaration, Optional<AssetProfile>> inferredNow = new HashMap<>();

        EffectiveProfiles(Asset asset, Timelines timelines, Set<AssetEvaluationFailure> failures)
        {
            this.asset = asset;
            this.timelines = timelines;
            this.failures = failures;
        }

        Optional<AssetProfile> at(TimeRange bucket)
        {
            AssetProfile declared = this.timelines.profile().at(bucket);
            if (!this.timelines.inferable())
                return Optional.of(declared);
            Optional<AssetProfile> recorded = this.timelines.inferred().at(bucket);
            if (recorded.isPresent())
                return recorded;
            Settings settings = this.timelines.settings().at(bucket);
            return this.inferredNow.computeIfAbsent(new Declaration(declared, settings), this::infer);
        }

        private Optional<AssetProfile> infer(Declaration declaration)
        {
            try {
                return Optional.of(AssetEvaluator.this.inferNow(this.asset, declaration.profile(), declaration.settings()));
            }
            catch (WombatEvaluationException e) {
                logger.error("Cannot resolve the profile of asset {}", this.asset.identity(), e);
                this.failures.add(new AssetEvaluationFailure(this.asset.identity(), e.getMessage()));
                return Optional.empty();
            }
        }
    }

    private record Declaration(AssetProfile profile, Settings settings) {}

    @FunctionalInterface
    private interface EvaluationCall
    {
        Optional<AssetEvaluation> run() throws WombatEvaluationException;
    }
}
