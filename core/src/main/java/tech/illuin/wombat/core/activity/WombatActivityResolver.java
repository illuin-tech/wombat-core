package tech.illuin.wombat.core.activity;

import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.module.AssetProcessor;
import tech.illuin.wombat.core.module.Settings;

import java.util.Optional;

public interface WombatActivityResolver extends AssetProcessor
{
    /**
     * Resolves the activity of the asset identified by {@code identity} over {@code range}, in a single call.
     * <p>
     * The asset may have changed its profile over {@code range}: each slot is resolved with the profile the asset had
     * then, {@link Versioned#at(TimeRange) at} each slot, or {@link Versioned#over(TimeRange) over} each version for a
     * query spanning several slots. {@link Versioned#current()} is what the asset has now, which a figure never depends on.
     *
     * @param profile  the profiles the asset had over {@code range}: the ones resolved where it left its profile to infer,
     *                 the ones it declared elsewhere
     * @param settings the settings the asset has now, e.g. the scope its usage is queried over
     * @param filter   the services to keep, when non-empty: the returned activity should hold those alone,
     *                 evaluation and cost resolvers should process the activity as is
     */
    Optional<AssetActivity> resolve(
        AssetIdentity identity,
        Versioned<Profile> profile,
        Settings settings,
        TimeRange range,
        AssetFilter filter
    ) throws WombatActivityException;
}
