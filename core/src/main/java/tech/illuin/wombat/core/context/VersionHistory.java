package tech.illuin.wombat.core.context;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.SparseVersioned;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;

import java.time.Instant;

/**
 * Tells what an asset had over time, so that each part of a range is resolved and evaluated with what the asset had
 * then rather than with what it has now: the profiles it declared, and the profiles resolved from them.
 * <p>
 * The {@link tech.illuin.wombat.core.source.AssetMonitor} submits to it, the
 * {@link tech.illuin.wombat.core.evaluation.AssetEvaluator} reads it. A host hands its own in
 * {@link tech.illuin.wombat.core.module.WombatServices}, else an {@link InMemoryVersionHistory} is used.
 */
public interface VersionHistory
{
    /**
     * @param asset the asset as it is now, which {@link Versioned#current()} tells
     * @return the profiles {@code asset} declared over {@code range}; by default the one it declares now
     */
    default Versioned<Profile> profiles(Asset asset, TimeRange range)
    {
        return Versioned.of(asset.profile());
    }

    /**
     * The profiles resolved from what {@code asset} declared over {@code range}, none where it declared no
     * {@link tech.illuin.wombat.core.asset.profile.InferableProfile}. The evaluator relies on a history keeping these:
     * <ul>
     *     <li>a submission resolved from a profile the asset declares no more is ignored;</li>
     *     <li>a submission of the profile the open version holds only updates its origin and warnings;</li>
     *     <li>a submission after a part without any covers that part from its start; with nothing resolved before, it
     *     starts when the asset began declaring the profile it was resolved from;</li>
     *     <li>a resolved version ends when the asset's declared profile changes.</li>
     * </ul>
     *
     * @param asset the asset as it is now
     */
    SparseVersioned<ResolvedProfile> inferred(Asset asset, TimeRange range);

    /**
     * Records {@code resolved} as the profile resolved for {@code asset} from {@code at}, unless its profile is the one
     * the history tells already or the asset declares another one since.
     *
     * @param asset the asset as it was when its profile was resolved, along with the profile it declared then
     */
    void submit(Asset asset, ResolvedProfile resolved, Instant at);
}
