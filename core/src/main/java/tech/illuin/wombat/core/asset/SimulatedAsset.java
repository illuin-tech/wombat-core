package tech.illuin.wombat.core.asset;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

/**
 * An asset evaluated with an activity given rather than resolved, e.g. one sketched in a simulation.
 */
public record SimulatedAsset(Asset asset, ActivityData activity)
{
    public SimulatedAsset
    {
        Objects.requireNonNull(asset, "asset cannot be null");
        Objects.requireNonNull(activity, "activity cannot be null");
    }

    /** A simulated asset of {@code type}, under the identity all simulated assets share. */
    public static SimulatedAsset of(AssetType type, AssetProfile profile, Settings settings, ActivityData activity)
    {
        AssetIdentity identity = AssetIdentity.of("simulated-asset", "simulated-environment", type);
        return new SimulatedAsset(new Asset(identity, type, profile, settings), activity);
    }
}
