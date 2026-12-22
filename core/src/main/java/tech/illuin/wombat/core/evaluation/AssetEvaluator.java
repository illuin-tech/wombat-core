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
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatServices;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
    private final WombatServices services;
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
        this.services = services;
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
     * Resolves the activity of {@code asset} as given, its profile and settings applying over the whole {@code range}:
     * meant for a host evaluating an asset outside of its context, e.g. a simulated one.
     */
    public Optional<AssetActivity> computeActivity(Asset asset, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        Optional<WombatActivityResolver> resolver = this.activityResolver(asset);
        if (resolver.isEmpty())
            return Optional.empty();
        return resolver.get().resolve(asset.identity(), Versioned.of(asset.profile()), asset.settings(), range, filter);
    }

    /**
     * Evaluates the impact of {@code activity} with {@code asset} as given: meant for a host evaluating an asset outside
     * of its context, e.g. a simulated one. A profile left to infer is not inferred.
     */
    public Optional<AssetEvaluation> computeImpact(Asset asset, ActivityData activity) throws WombatEvaluationException
    {
        return evaluate("impact", this.impactResolver(asset), asset.identity(), ResolvedProfile.declared(asset.profile()), asset.settings(), activity);
    }

    /**
     * Evaluates the cost of {@code activity} with {@code asset} as given: meant for a host evaluating an asset outside of
     * its context, e.g. a simulated one. A profile left to infer is not inferred.
     */
    public Optional<AssetEvaluation> computeCost(Asset asset, ActivityData activity) throws WombatEvaluationException
    {
        return evaluate("cost", this.costResolver(asset), asset.identity(), ResolvedProfile.declared(asset.profile()), asset.settings(), activity);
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
     * <p>
     * Unchecked exceptions are caught too, as they would otherwise fail every asset's evaluation instead of this one's.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private void runEvaluation(
        Asset asset,
        TimeRange range,
        AssetFilter filter,
        Queue<AssetEvaluation> outputs,
        Queue<AssetActivity> activities,
        Set<AssetEvaluationFailure> failures
    ) {
        AssetIdentity identity = asset.identity();
        Settings settings = asset.settings();
        try {
            Optional<WombatActivityResolver> resolver = this.activityResolver(asset);
            if (resolver.isEmpty())
                return;
            Versioned<ResolvedProfile> profiles = this.profiles(asset, range);
            Optional<AssetActivity> activity = resolver.get().resolve(identity, profiles.map(ResolvedProfile::profile), settings, range, filter);
            if (activity.isEmpty())
                return;
            activities.add(activity.get());

            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (ActivityData data : activity.get().activity())
            {
                ResolvedProfile profile = profiles.at(data.range());
                futures.add(this.runAsync(identity, () -> evaluate("impact", this.impactResolver(asset), identity, profile, settings, data), outputs, failures));
                futures.add(this.runAsync(identity, () -> evaluate("cost", this.costResolver(asset), identity, profile, settings, data), outputs, failures));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }
        catch (WombatActivityException | WombatEvaluationException | RuntimeException e) {
            fail(identity, e, failures);
        }
    }

    /**
     * The profile each part of {@code range} is evaluated with: the one resolved then where the asset left it to infer,
     * the one it declared elsewhere.
     * <p>
     * A failing history throws unchecked exceptions, wrapped to tell it is the history that failed.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Versioned<ResolvedProfile> profiles(Asset asset, TimeRange range) throws WombatEvaluationException
    {
        try {
            VersionHistory history = this.services.versionHistory();
            return history.inferred(asset, range).orElse(history.profiles(asset, range).map(ResolvedProfile::declared));
        }
        catch (RuntimeException e) {
            throw new WombatEvaluationException("Cannot read the history of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    private Optional<WombatActivityResolver> activityResolver(Asset asset)
    {
        Optional<WombatActivityResolver> resolver = this.activityResolvers.get(asset);
        if (resolver.isEmpty())
            logger.debug("Skipping asset {}: no activity resolver accepts asset-type {}", asset.identity(), asset.type());
        return resolver;
    }

    private Optional<WombatEvaluationResolver> impactResolver(Asset asset)
    {
        return evaluationResolver("impact", this.impactResolvers, asset);
    }

    private Optional<WombatEvaluationResolver> costResolver(Asset asset)
    {
        return evaluationResolver("cost", this.costResolvers, asset);
    }

    private static Optional<WombatEvaluationResolver> evaluationResolver(String kind, ProcessorPool<WombatEvaluationResolver> resolvers, Asset asset)
    {
        Optional<WombatEvaluationResolver> resolver = resolvers.get(asset);
        if (resolver.isEmpty() && !resolvers.supports(asset))
            logger.debug("Skipping {} of asset {}: no {}-resolver registered for asset-type {}", kind, asset.identity().id(), kind, asset.type().name());
        else if (resolver.isEmpty())
            logger.warn("Skipping {} of asset {}: no {}-resolver accepts asset-type {}", kind, asset.identity().id(), kind, asset.type().name());
        return resolver;
    }

    /**
     * Unchecked exceptions are caught too, as they would otherwise fail every asset's evaluation instead of this one's.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private CompletableFuture<Void> runAsync(AssetIdentity identity, EvaluationCall call, Queue<AssetEvaluation> outputs, Set<AssetEvaluationFailure> failures)
    {
        return CompletableFuture.runAsync(() -> {
            try {
                call.run().ifPresent(outputs::add);
            }
            catch (WombatEvaluationException | RuntimeException e) {
                fail(identity, e, failures);
            }
        }, this.executorService);
    }

    private static void fail(AssetIdentity identity, Exception e, Set<AssetEvaluationFailure> failures)
    {
        logger.error("An error occurred while evaluating asset {}", identity, e);
        // Never null, as the report sorts its failures by reason
        failures.add(new AssetEvaluationFailure(identity, Objects.requireNonNullElseGet(e.getMessage(), e::toString)));
    }

    /**
     * @param resolver the resolver of this {@code kind} serving the asset, empty when none does: nothing is evaluated then
     * @param resolved the profile, declared or resolved, the asset is evaluated with over the activity's range
     */
    private static Optional<AssetEvaluation> evaluate(
        String kind,
        Optional<WombatEvaluationResolver> resolver,
        AssetIdentity identity,
        ResolvedProfile resolved,
        Settings settings,
        ActivityData activity
    ) throws WombatEvaluationException {
        if (resolver.isEmpty())
            return Optional.empty();

        Profile profile = resolved.profile();
        String over = activity.range().start() + "/" + activity.range().end();
        if (profile instanceof InferableProfile)
            throw new WombatEvaluationException("Cannot evaluate the " + kind + " of asset " + identity.id() + " over " + over + ": its profile is not inferred");
        if (!resolver.get().acceptProfile(profile))
        {
            throw new WombatEvaluationException(
                "Cannot evaluate the " + kind + " of asset " + identity.id() + " over " + over
                + ": its " + kind + "-resolver does not accept profile " + (profile == null ? "null" : profile.getClass().getSimpleName())
            );
        }
        AssetEvaluation evaluation = resolver.get().resolve(identity, profile, settings, activity);
        return Optional.of(evaluation instanceof AssetImpact impact ? impact.withProfileOrigin(resolved.origin(), resolved.warnings()) : evaluation);
    }

    @FunctionalInterface
    private interface EvaluationCall
    {
        Optional<AssetEvaluation> run() throws WombatEvaluationException;
    }
}
