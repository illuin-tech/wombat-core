package tech.illuin.wombat.core.evaluation.impact.kubernetes;

import com.fasterxml.jackson.annotation.JsonInclude;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.profile.kubernetes.ServerProfile;
import tech.illuin.wombat.core.evaluation.impact.commons.Footprint;
import tech.illuin.wombat.core.evaluation.impact.commons.ServiceImpact;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;

/**
 * @param power the service's share of the power measured for its asset, which its use-phase impacts were computed from;
 *              {@link PowerDraw#NONE} when they were modelled from {@code loadPercent}
 */
public record KubernetesImpact(
    String serviceId,
    AssetType assetType,
    ServerProfile profile,
    double share,
    Footprint footprint,
    ClusterInfo location,
    ServerSpecification serverSpecification,
    double loadPercent,
    int nodeCount,
    @JsonInclude(NON_EMPTY) PowerDraw power
) implements ServiceImpact
{
    public KubernetesImpact
    {
        power = power != null ? power : PowerDraw.NONE;
    }
}
