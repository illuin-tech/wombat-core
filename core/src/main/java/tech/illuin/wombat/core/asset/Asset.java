package tech.illuin.wombat.core.asset;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.AssetType;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type", visible = true)
public interface Asset
{
    @NotNull @Valid
    AssetIdentity identity();

    @JsonIgnore
    AssetType type();

    @NotNull
    AssetProfile profile();

    /**
     * The settings its resolvers read when resolving, derived from the asset's own fields: a change of it, as of its
     * profile, gives the asset a new {@link AssetVersion}.
     *
     * @return {@link AssetConfiguration#NONE} unless the asset's resolvers read some
     */
    @JsonIgnore
    default AssetConfiguration configuration()
    {
        return AssetConfiguration.NONE;
    }
}
