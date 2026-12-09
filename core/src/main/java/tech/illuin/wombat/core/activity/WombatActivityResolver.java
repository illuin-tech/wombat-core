package tech.illuin.wombat.core.activity;

import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.AssetProcessor;

import java.util.Optional;

public interface WombatActivityResolver extends AssetProcessor
{
    /**
     * Resolves the activity of the asset identified by {@code identity} over {@code range}, a range over which the asset
     * had a single {@link tech.illuin.wombat.core.asset.AssetVersion version}, declaring {@code profile}.
     * <p>
     * The asset's type and its configuration over {@code range} are read through
     * {@link tech.illuin.wombat.core.module.WombatServices#versions()}, never from the asset the factory was given: that
     * one is the asset as it is now, which it may not have been over {@code range}.
     *
     * @param profile the profile the asset declared over {@code range}
     * @param filter  the services to keep, when non-empty: the returned activity should hold those alone,
     *                evaluation and cost resolvers should process the activity as is
     */
    Optional<AssetActivity> resolve(AssetIdentity identity, AssetProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException;
}
