package tech.illuin.wombat.core.asset;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

/**
 * An asset: what every asset has, plus the profile and the settings of its module's classes.
 * <p>
 * Written {@code {id, environmentId, type, profile, settings}}: the type names the module whose
 * {@link tech.illuin.wombat.core.module.WombatModule#profileClass() profile} and
 * {@link tech.illuin.wombat.core.module.WombatModule#settingsClass() settings} classes read the last two, which a host
 * does with the module at hand.
 *
 * @param settings {@link Settings#NONE} when the module declares none
 */
public record Asset(
    @NotNull @Valid AssetIdentity identity,
    @NotNull AssetType type,
    @NotNull @Valid AssetProfile profile,
    @NotNull @Valid Settings settings
) {
    public Asset
    {
        Objects.requireNonNull(identity, "identity cannot be null");
        Objects.requireNonNull(type, "type cannot be null");
        Objects.requireNonNull(profile, "profile cannot be null");
        settings = Objects.requireNonNullElse(settings, Settings.NONE);
        if (!type.name().equals(identity.assetType()))
            throw new IllegalArgumentException("asset " + identity.id() + " is of type " + identity.assetType() + ", not " + type.name());
    }

    public static Asset of(AssetIdentity identity, AssetType type, AssetProfile profile, Settings settings)
    {
        return new Asset(identity, type, profile, settings);
    }
}
