package tech.illuin.wombat.core.source;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContext;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ProcessorPool;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.core.source.persistence.WombatPersistenceException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.*;
import java.util.stream.Collectors;

public class AssetMonitor implements AutoCloseable
{
    private final WombatContextProvider contextProvider;
    private final ProcessorPool<WombatSource> sources;
    private final ProcessorPool<WombatProfileResolver> profileResolvers;
    private final VersionHistory versionHistory;
    private final WombatMetricPersister persister;
    private final ExecutorService executorService;
    private final Map<AssetIdentity, Semaphore> semaphores;
    private final Map<AssetIdentity, Instant> lastActivation;

    private static final Logger logger = LoggerFactory.getLogger(AssetMonitor.class);

    public AssetMonitor(WombatContextProvider contextProvider, WombatServices services, WombatMetricPersister persister)
    {
        this(contextProvider, services, persister, Executors.newVirtualThreadPerTaskExecutor());
    }

    public AssetMonitor(WombatContextProvider contextProvider, WombatServices services, WombatMetricPersister persister, ExecutorService executorService)
    {
        this.sources = new ProcessorPool<>("source", services);
        this.profileResolvers = new ProcessorPool<>("profile-resolver", services);
        this.versionHistory = services.versionHistory();
        this.contextProvider = contextProvider;
        this.persister = persister;
        this.executorService = executorService;
        this.semaphores = new ConcurrentHashMap<>();
        this.lastActivation = new ConcurrentHashMap<>();
    }

    public AssetMonitor register(ModuleType type, ProcessorFactory<WombatSource> factory)
    {
        if (this.sources.registered(type))
        {
            logger.trace("Source for {} was already registered", type.name());
            return this;
        }
        this.sources.register(type, factory);
        return this;
    }

    public AssetMonitor registerProfileResolver(ModuleType type, ProcessorFactory<WombatProfileResolver> factory)
    {
        this.profileResolvers.register(type, factory);
        return this;
    }

    public void trigger()
    {
        Instant heartbeat = Instant.now();
        WombatContext context = this.contextProvider.provide();

        this.prune(context.assets().stream()
            .map(Asset::identity)
            .collect(Collectors.toSet())
        );

        for (Environment environment : context.environments())
        {
            environment.assets().stream()
                .filter(asset -> asset.settings() instanceof Monitorable)
                .filter(this.sources::supports)
                .forEach(asset -> {
                    Instant lastActivated = this.lastActivation.computeIfAbsent(asset.identity(), id -> Instant.MIN);

                    Monitorable monitorable = (Monitorable) asset.settings();
                    Period period = monitorable.period() != null ? monitorable.period() : Period.ZERO;
                    if (!lastActivated.plus(period.asDuration()).isBefore(heartbeat))
                    {
                        logger.trace("Asset {} not ready to be triggered", asset);
                        return;
                    }
                    this.lastActivation.put(asset.identity(), heartbeat);

                    Semaphore semaphore = this.semaphore(asset.identity());
                    this.executorService.execute(() -> {
                        semaphore.acquireUninterruptibly();
                        try {
                            this.runSource(
                                heartbeat,
                                lastActivated != Instant.MIN ? lastActivated : null,
                                asset
                            );
                        }
                        finally {
                            semaphore.release();
                        }
                    });
                });
        }
    }

    /**
     * Discards the source and the profile-resolver of the asset identified by {@code identity}, so they are built again
     * on the next trigger.
     * <p>
     * Meant to be called when an asset's settings changed: they are otherwise kept for as long as the asset is in the
     * context. Waits for an ongoing run of that asset to complete before discarding them.
     */
    public void refresh(AssetIdentity identity)
    {
        Semaphore semaphore = this.semaphore(identity);
        semaphore.acquireUninterruptibly();
        try {
            this.sources.invalidate(identity);
            this.profileResolvers.invalidate(identity);
        }
        finally {
            semaphore.release();
        }
    }

    /**
     * Resolves the profile of an asset leaving it to infer before polling its source, so that every sample is covered by
     * a profile resolved before it; the source is handed the resolved profile, the declared one when it cannot be.
     */
    private void runSource(Instant heartbeat, Instant lastActivation, Asset asset)
    {
        Optional<WombatSource> source = this.sources.get(asset);
        if (source.isEmpty())
        {
            logger.trace("Skipping asset {}: no source accepts asset-type {}", asset.identity().id(), asset.type().name());
            return;
        }

        Profile profile = asset.profile() instanceof InferableProfile
            ? this.resolveProfile(asset, heartbeat).orElse(asset.profile())
            : asset.profile();
        try {
            logger.debug("Monitor triggered for asset {}", asset.identity().id());
            List<MetricData> data = source.get().source(asset.identity(), profile, asset.settings(), heartbeat, lastActivation);
            this.persister.persist(asset.identity(), asset.type(), data);
        }
        catch (WombatSourceException | WombatPersistenceException e) {
            logger.error("Monitoring failed for asset {}: {}", asset.identity().id(), e.getMessage(), e);
        }
    }

    /**
     * Unchecked exceptions are caught too: a failing factory, resolver or history would otherwise end the run before the
     * source is polled.
     *
     * @return the profile resolved now, submitted to the history; empty when no profile-resolver accepts the asset or it fails
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<Profile> resolveProfile(Asset asset, Instant heartbeat)
    {
        try {
            Optional<WombatProfileResolver> resolver = this.profileResolvers.get(asset);
            if (resolver.isEmpty())
            {
                logger.warn("Asset {} leaves its profile to infer, but no profile-resolver accepts asset-type {}", asset.identity().id(), asset.type().name());
                return Optional.empty();
            }
            ResolvedProfile resolved = resolver.get().resolve(asset.identity(), asset.profile(), asset.settings());
            this.versionHistory.submit(asset, resolved, heartbeat);
            return Optional.of(resolved.profile());
        }
        catch (WombatEvaluationException | RuntimeException e) {
            logger.error("Cannot resolve the profile of asset {}: {}", asset.identity().id(), e.getMessage(), e);
            return Optional.empty();
        }
    }

    /**
     * Forgets everything kept for assets that are no longer in the context.
     */
    private void prune(Set<AssetIdentity> identities)
    {
        this.lastActivation.keySet().retainAll(identities);

        List<AssetIdentity> removed = this.semaphores.keySet().stream()
            .filter(id -> !identities.contains(id))
            .toList();

        // Discarded from the executor, so that a run still in progress for a removed asset does not hold up the trigger.
        for (AssetIdentity identity : removed)
        {
            this.executorService.execute(() -> {
                this.refresh(identity);
                this.semaphores.remove(identity);
            });
        }
    }

    private Semaphore semaphore(AssetIdentity identity)
    {
        return this.semaphores.computeIfAbsent(identity, id -> new Semaphore(1, true));
    }

    @Override
    public void close()
    {
        this.executorService.close();
        this.sources.close();
        this.profileResolvers.close();
    }
}
