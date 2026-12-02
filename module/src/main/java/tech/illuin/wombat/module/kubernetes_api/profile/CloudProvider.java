package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.KnownTerm;

/**
 * The cloud providers the placement of a node tells ({@link CloudPlacement}), as Wombat names them.
 */
public enum CloudProvider implements KnownTerm
{
    aws,
    azure,
    gcp,
    ovhcloud,
    scaleway,
    ;

    @Override
    public ServerProviderId term()
    {
        return ServerProviderId.of(this.name());
    }
}
