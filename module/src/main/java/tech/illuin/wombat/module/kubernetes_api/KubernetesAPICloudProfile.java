package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.kubernetes.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

@JsonClassDescription("Cloud instances backing the cluster's nodes")
public record KubernetesAPICloudProfile(
    @NotNull @JsonPropertyDescription("Infrastructure provider") ServerProviderId provider,
    // The kebab-case @JsonAlias read assets persisted before 0.15, when properties were named that way
    @NotNull @JsonPropertyDescription("Instance type of the nodes, e.g. m5.xlarge or n2-standard-4") @JsonAlias("instance-type") CloudInstanceId instanceType,
    @NotNull @JsonPropertyDescription("Country hosting the nodes") Country location,
    @NotNull @JsonPropertyDescription("Expected operational lifespan of the hardware") Lifetime lifespan,
    @Positive @JsonProperty(defaultValue = "1") @JsonPropertyDescription("Number of identical nodes") int nodeCount
) implements KubernetesAPIServerProfile, CloudServerProfile
{
    public KubernetesAPICloudProfile
    {
        if (nodeCount <= 0)
            nodeCount = 1;
    }
}
