package tech.illuin.wombat.core.module;

import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.term.TermResolver;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * System components handed to every {@link ProcessorFactory}, whichever asset it builds a processor for.
 * <p>
 * Grouped in a single parameter so that a new service can be introduced without breaking existing factories.
 *
 * @param secrets  the credentials assets reference by key
 * @param metrics  the metrics sourced so far, for the components resolving activity out of them
 * @param terms    the translation of terms, for the components calling a system with a vocabulary of its own
 * @param settings the settings of the modules that have some, by the name of their module's type; a module given none
 *                 applies its defaults
 * @param versions the type and the versions of the assets being resolved, their settings in particular: the host
 *                 gives {@link AssetVersions#UNBOUND}, which each {@link tech.illuin.wombat.core.evaluation.AssetEvaluator}
 *                 replaces with its own
 */
public record WombatServices(
    SecretResolver secrets,
    MetricResolvers metrics,
    TermResolver terms,
    Map<String, Settings> settings,
    AssetVersions versions
) {
    public WombatServices
    {
        Objects.requireNonNull(secrets, "secrets cannot be null");
        Objects.requireNonNull(metrics, "metrics cannot be null");
        Objects.requireNonNull(terms, "terms cannot be null");
        settings = Map.copyOf(Objects.requireNonNull(settings, "settings cannot be null"));
        versions = Objects.requireNonNullElse(versions, AssetVersions.UNBOUND);
    }

    /** Services whose versions are {@link AssetVersions#UNBOUND}, until an evaluator binds them. */
    public WombatServices(SecretResolver secrets, MetricResolvers metrics, TermResolver terms, Map<String, Settings> settings)
    {
        this(secrets, metrics, terms, settings, AssetVersions.UNBOUND);
    }

    /**
     * @return these services, with {@code versions} telling of the assets being resolved
     */
    public WombatServices withVersions(AssetVersions versions)
    {
        return new WombatServices(this.secrets, this.metrics, this.terms, this.settings, versions);
    }

    /**
     * @return the settings given for the module of type {@code type}, empty when it was given none
     */
    public Optional<Settings> settings(ModuleType type)
    {
        return Optional.ofNullable(this.settings.get(type.name()));
    }

    /**
     * @return the settings given for the module of type {@code type}, cast to {@code expected}, empty when it was given none
     */
    public <S extends Settings> Optional<S> settings(ModuleType type, Class<S> expected)
    {
        return this.settings(type).map(expected::cast);
    }
}
