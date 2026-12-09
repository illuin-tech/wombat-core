package tech.illuin.wombat.core.context;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetVersion;

import java.util.List;

/**
 * Tells which versions an asset had over time, each a profile and a configuration, so that each part of a range is
 * resolved and evaluated with what the asset declared then rather than with what it declares now.
 * <p>
 * A declared profile asking to be inferred is resolved afterwards, version by version, by the
 * {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} of the asset's module, which infers it as it is now.
 */
@FunctionalInterface
public interface VersionHistory
{
    /** No history: the asset is evaluated as it is now over any range. */
    VersionHistory CURRENT = (asset, range) -> List.of(AssetVersion.current(asset, range));

    /**
     * @param asset the asset as it is now
     * @return the versions the asset had over {@code range}, ordered and not overlapping; a part of the range no version
     *         covers takes the version before it, or the first one. Empty when nothing is known of the asset, which is
     *         then evaluated as it is now.
     */
    List<AssetVersion> versions(Asset asset, TimeRange range);
}
