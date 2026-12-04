package tech.illuin.wombat.core.context;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;

import java.util.List;

/**
 * Tells which profiles an asset declared over time, so that each part of a range is evaluated with the profile the
 * asset had then rather than the one it has now.
 * <p>
 * A declared profile asking to be inferred is resolved afterwards, period by period: with the profiles the host
 * recorded as {@link #inferred(Asset, ProfilePeriod) inferred} over the period, or else by the
 * {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} of the asset's module, which infers it as it is now.
 */
@FunctionalInterface
public interface ProfileHistory
{
    /** No history: the asset is evaluated with its current profile over any range. */
    ProfileHistory CURRENT = (asset, range) -> List.of(ProfilePeriod.of(range, asset.profile()));

    /**
     * @param asset the asset as it is now
     * @return the periods during which the asset had each of its profiles over {@code range}, ordered and not overlapping;
     *         a part of the range no period covers takes the profile of the period before it, or of the first one.
     *         Empty when nothing is known of the asset, which is then evaluated with its current profile.
     */
    List<ProfilePeriod> periods(Asset asset, TimeRange range);

    /**
     * Asked for the assets a {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} accepts, and for the
     * periods an asset declared a profile left to infer ({@link tech.illuin.wombat.core.asset.profile.InferableProfile})
     * even when none accepts it now, e.g. since it declares its profile. A host keeps this history by recording what
     * {@link tech.illuin.wombat.core.evaluation.AssetEvaluator#inferProfile(Asset)} tells over time.
     *
     * @param declared a period over which the asset declared one profile
     * @return the profiles recorded as inferred from {@code declared}'s profile over its range, ordered and not
     *         overlapping, read like {@link #periods(Asset, TimeRange)}. Empty when none was recorded, the profile-resolver
     *         then inferring it as it is now.
     */
    default List<ProfilePeriod> inferred(Asset asset, ProfilePeriod declared)
    {
        return List.of();
    }
}
