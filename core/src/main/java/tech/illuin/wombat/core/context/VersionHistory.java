package tech.illuin.wombat.core.context;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.module.Settings;

import java.util.Optional;

/**
 * Tells what an asset declared over time, so that each part of a range is resolved and evaluated with what the asset had
 * then rather than with what it has now: one timeline per part, its profile, its settings, and the profiles inferred
 * from them.
 * <p>
 * Each timeline is the asset as it is now when nothing is known of it: by default, there is no history.
 */
public interface VersionHistory
{
    /** No history: an asset is evaluated as it is now over any range. */
    VersionHistory CURRENT = new VersionHistory() {};

    /**
     * @param asset the asset as it is now, which {@link Versioned#current()} tells
     */
    default Versioned<Profile> profiles(Asset asset, TimeRange range)
    {
        return Versioned.of(asset.profile());
    }

    /**
     * @param asset the asset as it is now, which {@link Versioned#current()} tells
     */
    //FIXME: drop versioning for Settings
    default Versioned<Settings> settings(Asset asset, TimeRange range)
    {
        return Versioned.of(asset.settings());
    }

    /**
     * Asked for the assets a {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} accepts. A host keeps this
     * history by recording what {@link tech.illuin.wombat.core.evaluation.AssetEvaluator#recordProfile(Asset)} tells
     * over time, and an empty version when the asset's profile or settings change, since what was inferred from the
     * former ones may no longer hold.
     *
     * @return the profiles inferred over time; an empty version is inferred when the asset is evaluated, as it is then
     */
    //TODO: encode optional nature in type (SparseVersioned?)
    //TODO: mySparsed.ifPresentOrElse(myStdVersion)
    //TODO: stdVersion.at(time).branch(
    //            p -> p instanceof InferableProfile,
    //            p -> history.inferred(asset, range).at(time),
    //            p -> p
    //         )
    default Versioned<Optional<Profile>> inferred(Asset asset, TimeRange range)
    {
        return Versioned.of(Optional.empty());
    }
}
