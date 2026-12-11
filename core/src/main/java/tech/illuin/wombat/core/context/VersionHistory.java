package tech.illuin.wombat.core.context;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.profile.RecordedProfilePeriod;

import java.util.List;

/**
 * Tells which versions an asset had over time, each a profile and a configuration, so that each part of a range is
 * resolved and evaluated with what the asset declared then rather than with what it declares now.
 * <p>
 * A declared profile asking to be inferred is resolved afterwards, version by version: with the profiles the host
 * recorded as {@link #inferred(Asset, AssetVersion) inferred} over the version, else by the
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

    /**
     * Asked for the versions of the assets a {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} accepts. A
     * host keeps this history by recording what
     * {@link tech.illuin.wombat.core.evaluation.AssetEvaluator#recordProfile(Asset)} tells over time, as it is told: the
     * resolver reads it back.
     *
     * @param version a version of the asset, over the part of its range being evaluated
     * @return the profiles recorded as inferred from {@code version}'s profile over its range, ordered and not
     *         overlapping, read like {@link #versions(Asset, TimeRange)}. Empty when none was recorded, the
     *         profile-resolver then inferring it as it is now.
     */
    default List<RecordedProfilePeriod> inferred(Asset asset, AssetVersion version)
    {
        return List.of();
    }
}
