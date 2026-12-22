package tech.illuin.wombat.core.module;

import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.context.InMemoryVersionHistory;
import tech.illuin.wombat.core.context.VersionHistory;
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
 * @param secrets        the credentials assets reference by key
 * @param metrics        the metrics sourced so far, for the components resolving activity out of them
 * @param terms          the translation of terms, for the components calling a system with a vocabulary of its own
 * @param settings       the settings of the modules that have some, by the name of their module's type; a module given
 *                       none applies its defaults
 * @param versionHistory what the assets had over time, which the monitor submits resolved profiles to and the evaluator
 *                       reads; an {@link InMemoryVersionHistory} when null
 */
public record WombatServices(
    SecretResolver secrets,
    MetricResolvers metrics,
    TermResolver terms,
    Map<String, Settings> settings,
    VersionHistory versionHistory
) {
    public WombatServices
    {
        Objects.requireNonNull(secrets, "secrets cannot be null");
        Objects.requireNonNull(metrics, "metrics cannot be null");
        Objects.requireNonNull(terms, "terms cannot be null");
        settings = Map.copyOf(Objects.requireNonNull(settings, "settings cannot be null"));
        versionHistory = Objects.requireNonNullElseGet(versionHistory, InMemoryVersionHistory::new);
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
