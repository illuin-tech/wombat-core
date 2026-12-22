package tech.illuin.wombat.core.asset.profile.kubernetes;

import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.Profile;

public sealed interface ServerProfile extends Profile permits CloudServerProfile, BareServerProfile
{
    @NotNull
    Country location();

    @NotNull
    Lifetime lifespan();

    default int nodeCount()
    {
        return 1;
    }
}
