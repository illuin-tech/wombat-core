package tech.illuin.wombat.core.asset.profile.kubernetes;

import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

public non-sealed interface CloudServerProfile extends ServerProfile
{
    @NotNull
    ServerProviderId provider();

    @NotNull
    CloudInstanceId instanceType();
}
