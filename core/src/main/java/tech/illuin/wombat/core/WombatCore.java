package tech.illuin.wombat.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.asset.PatchableAsset;
import tech.illuin.wombat.core.context.ProfileHistory;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.source.AssetMonitor;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

public final class WombatCore implements AutoCloseable
{
    /* Ordered: the family modules of a family are tried in registration order */
    private final Map<String, WombatModule> modules;
    /* By module name, built when the module is registered */
    private final Map<String, Referential> referentials;
    private final WombatContextProvider contextProvider;
    private final WombatServices services;
    private final WombatMetricPersister persister;

    private static final Logger logger = LoggerFactory.getLogger(WombatCore.class);

    public WombatCore(
        WombatContextProvider contextProvider,
        WombatServices services,
        WombatMetricPersister persister,
        Collection<WombatModule> modules
    ) {
        this.contextProvider = contextProvider;
        this.services = services;
        this.persister = persister;
        this.modules = new LinkedHashMap<>();
        this.referentials = new LinkedHashMap<>();
        for (WombatModule module : modules)
            this.register(module);
        this.reportMissingFeatures();
    }

    private void register(WombatModule module)
    {
        String name = module.type().name();
        if (this.modules.containsKey(name))
            throw new IllegalArgumentException("A module was already registered under " + name + " with type " + this.modules.get(name).getClass().getSimpleName());

        switch (module.type())
        {
            case AssetType type when module.assetClass().isEmpty() ->
                throw new IllegalArgumentException("Module " + type.name() + " defines an asset-type but no asset class");
            case AssetType type when module.profileResolver().isPresent() && !PatchableAsset.class.isAssignableFrom(module.assetClass().get()) ->
                throw new IllegalArgumentException(
                    "Module " + type.name() + " provides a profile-resolver but its asset class " + module.assetClass().get().getSimpleName() + " is not a PatchableAsset"
                );
            case FamilyType type when module.assetClass().isPresent() ->
                throw new IllegalArgumentException("Module " + type.name() + " serves family " + type.family() + " but declares an asset class");
            default -> {}
        }

        Optional<Referential> referential = module.referential().map(factory -> factory.create(this.services));
        Optional<Vocabulary> vocabulary = referential.map(Referential::vocabulary);
        if (vocabulary.filter(Vocabulary.WOMBAT::equals).isPresent())
            throw new IllegalArgumentException("Module " + name + " declares vocabulary " + Vocabulary.WOMBAT + ", which belongs to Wombat itself");
        Optional<String> declaring = vocabulary.flatMap(this::declaringModule);
        if (declaring.isPresent())
            throw new IllegalArgumentException("Module " + name + " declares vocabulary " + vocabulary.get() + ", already declared by module " + declaring.get());

        this.modules.put(name, module);
        referential.ifPresent(built -> this.referentials.put(name, built));
        logger.info("Registered module {} under {}", module.getClass().getSimpleName(), name);
    }

    public AssetMonitor createMonitor()
    {
        return this.createMonitor(Executors.newVirtualThreadPerTaskExecutor());
    }

    public AssetMonitor createMonitor(ExecutorService executorService)
    {
        logger.info("Creating wombat source-monitor out of {} registered modules", this.modules.size());
        AssetMonitor monitor = new AssetMonitor(this.contextProvider, this.services, this.persister, executorService);

        for (WombatModule module : this.modules.values())
        {
            module.source().ifPresentOrElse(
                factory -> monitor.register(module.type(), factory),
                () -> logger.debug("Skipping monitor registration for module {}", module.type().name())
            );
        }
        return monitor;
    }

    public AssetEvaluator createEvaluator()
    {
        return this.createEvaluator(ProfileHistory.CURRENT);
    }

    /**
     * @param profileHistory the profiles assets declared over time, so that each part of a range is evaluated with the
     *                       profile its asset had then
     */
    public AssetEvaluator createEvaluator(ProfileHistory profileHistory)
    {
        logger.info("Creating wombat impact-calculator out of {} registered modules", this.modules.size());
        AssetEvaluator calculator = new AssetEvaluator(this.contextProvider, this.services, profileHistory);

        for (WombatModule module : this.modules.values())
        {
            module.activityResolver().ifPresent(factory -> calculator.registerActivityResolver(module.type(), factory));
            module.impactResolver().ifPresent(factory -> calculator.registerImpactResolver(module.type(), factory));
            module.costResolver().ifPresent(factory -> calculator.registerCostResolver(module.type(), factory));
            module.profileResolver().ifPresent(factory -> calculator.registerProfileResolver(module.type(), factory));
        }

        return calculator;
    }

    /**
     * @return the referentials of the registered modules, by module name, in registration order
     */
    public Map<String, Referential> referentials()
    {
        return Collections.unmodifiableMap(this.referentials);
    }

    @Override
    public void close()
    {
        for (Referential referential : this.referentials.values())
            closeQuietly(referential);
        for (WombatModule module : this.modules.values())
            module.close();
    }

    /* Once per core, as a host may create many evaluators out of the same modules */
    private void reportMissingFeatures()
    {
        for (WombatModule module : this.modules.values())
        {
            if (!(module.type() instanceof AssetType type))
                continue;

            if (!this.provides(type, WombatModule::activityResolver))
                logger.error("No activity-resolver available for asset-type {}, its assets will not be evaluated", type.name());
            if (!this.provides(type, WombatModule::impactResolver))
                logger.error("No impact-resolver available for asset-type {}, impacts of its assets will not be evaluated", type.name());
            /* Cost is optional, and no built-in module prices anything yet */
            if (!this.provides(type, WombatModule::costResolver))
                logger.info("No cost-resolver available for asset-type {}, costs of its assets will not be evaluated", type.name());
        }
    }

    /**
     * @return whether the module of {@code type}, or a family module of its family, provides the feature
     */
    private boolean provides(AssetType type, Function<WombatModule, Optional<? extends ProcessorFactory<?>>> feature)
    {
        return this.modules.values().stream()
            .filter(module -> isServedBy(type, module.type()))
            .anyMatch(module -> feature.apply(module).isPresent());
    }

    private Optional<String> declaringModule(Vocabulary vocabulary)
    {
        return this.referentials.entrySet().stream()
            .filter(entry -> entry.getValue().vocabulary().equals(vocabulary))
            .map(Map.Entry::getKey)
            .findFirst();
    }

    /* A referential failing to close must not prevent closing the others, nor the modules. */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private static void closeQuietly(Referential referential)
    {
        if (!(referential instanceof AutoCloseable closeable))
            return;

        try {
            closeable.close();
        }
        catch (Exception e) {
            logger.error("Could not close the referential of vocabulary {}: {}", referential.vocabulary(), e.getMessage(), e);
        }
    }

    private static boolean isServedBy(AssetType type, ModuleType moduleType)
    {
        return switch (moduleType)
        {
            case AssetType own -> own.name().equals(type.name());
            case FamilyType family -> family.family() == type.family();
        };
    }
}
