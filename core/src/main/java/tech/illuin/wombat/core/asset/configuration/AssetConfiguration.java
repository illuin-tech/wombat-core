package tech.illuin.wombat.core.asset.configuration;

/**
 * The settings of an asset its resolvers read when resolving: the alter-ego of its
 * {@link tech.illuin.wombat.core.asset.profile.AssetProfile} for what is not hardware nor usage, e.g. the scope a usage
 * API is queried over. Like the profile, it may change over time: an asset changing either has a new
 * {@link tech.illuin.wombat.core.asset.AssetVersion}, and each part of a range is resolved with the configuration of
 * the version covering it, read through {@link tech.illuin.wombat.core.module.AssetVersions}.
 * <p>
 * An asset derives it from its own fields ({@link tech.illuin.wombat.core.asset.Asset#configuration()}): its definition
 * does not change. Settings only read when building a component (URLs, proxies, secret keys) are not part of it: they
 * are the asset's current ones. Implementations are records, compared by value.
 */
public interface AssetConfiguration
{
    /** The configuration of an asset whose resolvers read nothing from it. */
    AssetConfiguration NONE = NoConfiguration.NONE;

    enum NoConfiguration implements AssetConfiguration
    {
        NONE
    }
}
