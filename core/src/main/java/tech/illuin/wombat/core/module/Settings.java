package tech.illuin.wombat.core.module;

/**
 * The settings of a module, of one class for the module as a whole and for each asset of its type: e.g. the endpoint
 * of the API an impact methodology calls, or the namespaces a cluster is polled over.
 * <p>
 * A module declares the class with {@link WombatModule#settingsClass()}, a record described with Jackson and Jakarta
 * annotations. The host hands the module's own to the core in {@link WombatServices}, from which a factory reads them
 * with {@link WombatServices#settings(tech.illuin.wombat.core.asset.type.ModuleType, Class)}; each asset carries its own
 * in {@link tech.illuin.wombat.core.asset.Asset#settings()}.
 */
public interface Settings
{
    /** The settings of an asset whose module declares none. */
    Settings NONE = NoSettings.NONE;

    enum NoSettings implements Settings
    {
        NONE
    }
}
