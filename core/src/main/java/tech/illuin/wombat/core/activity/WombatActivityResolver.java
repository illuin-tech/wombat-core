package tech.illuin.wombat.core.activity;

import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.AssetProcessor;

import java.util.Optional;

public interface WombatActivityResolver extends AssetProcessor
{
    /**
     * Resolves the activity of {@code asset} over {@code range}, a range over which the asset declared {@code profile}.
     * <p>
     * The profile is read from {@code profile}, never from {@link Asset#profile()}: that one is the asset's current
     * profile, which it may not have had over {@code range}. The asset's other settings are its current ones.
     *
     * @param profile the profile the asset declared over {@code range}
     * @param filter  the services to keep, when non-empty: the returned activity should hold those alone,
     *                evaluation and cost resolvers should process the activity as is
     */
    Optional<AssetActivity> resolve(Asset asset, AssetProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException;
}
