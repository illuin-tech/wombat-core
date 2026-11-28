package tech.illuin.wombat.module.scaphandre;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.module.kubernetes_api.profile.InferableServerProfile;

@JsonClassDescription("Hardware of the cluster's nodes, inferred from their capacity as kube-state-metrics exports it to Prometheus")
public record ScaphandreInferredProfile(
    @JsonPropertyDescription("Country hosting the nodes, the world when omitted") Country location,
    @JsonPropertyDescription("Expected operational lifespan of the hardware, 5 years when omitted") Lifetime lifespan
) implements ScaphandreServerProfile, InferableServerProfile
{
    public static final ScaphandreInferredProfile DEFAULT = new ScaphandreInferredProfile(null, null);
}
