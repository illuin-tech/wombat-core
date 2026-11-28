package tech.illuin.wombat.module.kepler;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.module.kubernetes_api.profile.InferableServerProfile;

@JsonClassDescription(
    "Hardware of the cluster's nodes, inferred from Prometheus: their capacity from kube-state-metrics and their CPUs and GPUs from Kepler, "
    + "else Kepler's CPUs with memory assumed"
)
public record KeplerInferredProfile(
    @JsonPropertyDescription("Country hosting the nodes, the world when omitted") Country location,
    @JsonPropertyDescription("Expected operational lifespan of the hardware, 5 years when omitted") Lifetime lifespan
) implements KeplerServerProfile, InferableServerProfile
{
    public static final KeplerInferredProfile DEFAULT = new KeplerInferredProfile(null, null);
}
