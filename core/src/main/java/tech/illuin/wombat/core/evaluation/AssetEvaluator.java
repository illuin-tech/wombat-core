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
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContext;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ProcessorPool;
import tech.illuin.wombat.core.module.WombatServices;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
    private final VersionHistory versionHistory;
    private final ExecutorService executorService;

    private static final Logger logger = LoggerFactory.getLogger(AssetEvaluator.class);

    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services)
    {
        this(contextProvider, services, Executors.newVirtualThreadPerTaskExecutor());
    }

    /**
     * Each part of a range is resolved and evaluated with the profile its asset had then, which the
     * {@link VersionHistory} of {@code services} tells.
     */
    public AssetEvaluator(WombatContextProvider contextProvider, WombatServices services, ExecutorService executorService)
    {
        this.contextProvider = contextProvider;
        this.activityResolvers = new ProcessorPool<>("activity-resolver", services);
        this.impactResolvers = new ProcessorPool<>("impact-resolver", services);
        this.costResolvers = new ProcessorPool<>("cost-resolver", services);
        this.versionHistory = services.versionHistory();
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
    }

    /**
     * Resolves the activity of {@code asset} as given, with {@code profile} and its current settings: meant for a host
     * evaluating an asset outside of its context, e.g. a simulated one.
     *
     * @param profile the profile {@code asset} had over {@code range}
     */
    public Optional<AssetActivity> computeActivity(Asset asset, Profile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        return this.resolveActivity(asset, Versioned.of(profile), range, filter);
    }

    /**
     * Evaluates the impact of {@code activity} with {@code profile} and the current settings of {@code asset}: meant for
     * a host evaluating an asset outside of its context, e.g. a simulated one. A profile left to infer is not inferred.
     *
     * @param profile the profile {@code asset} had over the activity's range
     */
    public Optional<AssetEvaluation> computeImpact(Asset asset, Profile profile, ActivityData activity) throws WombatEvaluationException
    {
        return this.impact(asset, ResolvedProfile.declared(profile), activity);
    }

    /**
     * Evaluates the cost of {@code activity} with {@code profile} and the current settings of {@code asset}: meant for
     * a host evaluating an asset outside of its context, e.g. a simulated one. A profile left to infer is not inferred.
     *
     * @param profile the profile {@code asset} had over the activity's range
     */
    public Optional<AssetEvaluation> computeCost(Asset asset, Profile profile, ActivityData activity) throws WombatEvaluationException
    {
        return this.cost(asset, ResolvedProfile.declared(profile), activity);
    }

    @Override
    public void close()
    {
        this.executorService.close();
        this.activityResolvers.close();
        this.impactResolvers.close();
        this.costResolvers.close();
    }

    private void retain(Set<AssetIdentity> identities)
    {
        this.activityResolvers.retain(identities);
        this.impactResolvers.retain(identities);
        this.costResolvers.retain(identities);
    }

    /**
     * Resolves the activity in one call, then evaluates each bucket with the profile the asset had over it: the impacts
     * and costs of the buckets run in parallel.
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
            Versioned<ResolvedProfile> profiles = this.profiles(asset, range);
            Optional<AssetActivity> activity = this.resolveActivity(asset, profiles.map(ResolvedProfile::profile), range, filter);
            if (activity.isEmpty())
                return;
            activities.add(activity.get());

            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (ActivityData data : activity.get().activity())
            {
                ResolvedProfile profile = profiles.at(data.range());
                futures.add(this.runAsync(asset, () -> this.impact(asset, profile, data), outputs, failures));
                futures.add(this.runAsync(asset, () -> this.cost(asset, profile, data), outputs, failures));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }
        catch (WombatActivityException | WombatEvaluationException e) {
           logger.error("An error occurred while evaluating asset {}", asset.identity(), e);
           failures.add(new AssetEvaluationFailure(asset.identity(), e.getMessage()));
        }
    }

    /**
     * The profile each part of {@code range} is evaluated with: the one resolved then where the asset left it to infer,
     * the one it declared elsewhere.
     * <p>
     * A failing history throws unchecked exceptions, which would fail every asset's evaluation instead of this one's.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Versioned<ResolvedProfile> profiles(Asset asset, TimeRange range) throws WombatEvaluationException
    {
        try {
            return this.versionHistory.inferred(asset, range)
                .orElse(this.versionHistory.profiles(asset, range).map(ResolvedProfile::declared));
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot read the history of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    private Optional<AssetActivity> resolveActivity(
        Asset asset,
        Versioned<Profile> profile,
        TimeRange range,
        AssetFilter filter
    ) throws WombatActivityException {
        Optional<WombatActivityResolver> resolver = this.activityResolvers.get(asset);

        if (resolver.isEmpty())
        {
            logger.debug("Skipping asset {}: no activity resolver accepts asset-type {}", asset.identity(), asset.type());
            return Optional.empty();
        }
        return resolver.get().resolve(asset.identity(), profile, asset.settings(), range, filter);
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
     * @param profile the profile, declared or resolved, {@code asset} is evaluated with over the activity's range
     */
    private Optional<AssetEvaluation> impact(Asset asset, ResolvedProfile profile, ActivityData activity) throws WombatEvaluationException
    {
        Optional<AssetEvaluation> evaluation = this.computeEvaluation("impact", this.impactResolvers, asset, profile.profile(), activity);
        if (evaluation.orElse(null) instanceof AssetImpact impact)
            return Optional.of(impact.withProfileOrigin(profile.origin(), profile.warnings()));
        return evaluation;
    }

    /**
     * @param profile the profile, declared or resolved, {@code asset} is evaluated with over the activity's range
     */
    private Optional<AssetEvaluation> cost(Asset asset, ResolvedProfile profile, ActivityData activity) throws WombatEvaluationException
    {
        return this.computeEvaluation("cost", this.costResolvers, asset, profile.profile(), activity);
    }

    private Optional<AssetEvaluation> computeEvaluation(
        String kind,
        ProcessorPool<WombatEvaluationResolver> resolvers,
        Asset asset,
        Profile profile,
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
        String over = activity.range().start() + "/" + activity.range().end();
        if (profile instanceof InferableProfile)
            throw new WombatEvaluationException("Cannot evaluate the " + kind + " of asset " + asset.identity().id() + " over " + over + ": its profile is not inferred");
        if (!resolver.get().acceptProfile(profile))
        {
            throw new WombatEvaluationException(
                "Cannot evaluate the " + kind + " of asset " + asset.identity().id() + " over " + over
                + ": its " + kind + "-resolver does not accept profile " + (profile == null ? "null" : profile.getClass().getSimpleName())
            );
        }
        return Optional.of(resolver.get().resolve(asset.identity(), profile, asset.settings(), activity));
    }

    @FunctionalInterface
    private interface EvaluationCall
    {
        Optional<AssetEvaluation> run() throws WombatEvaluationException;
    }
}
