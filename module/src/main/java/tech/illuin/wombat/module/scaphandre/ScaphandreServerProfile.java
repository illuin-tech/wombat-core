package tech.illuin.wombat.module.scaphandre;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;

/*
 * Scaphandre reads RAPL, which virtual machines expose only through its QEMU exporter on their hypervisor: its nodes are
 * bare servers, declared or inferred, and never cloud instances.
 */
@JsonClassDescription("Hardware of the cluster's nodes, a bare server specification or inferred from the metrics in Prometheus")
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = ScaphandreBareServerProfile.class, name = "server"),
    @JsonSubTypes.Type(value = ScaphandreInferredProfile.class, name = "inferred")
})
public sealed interface ScaphandreServerProfile extends AssetProfile permits ScaphandreBareServerProfile, ScaphandreInferredProfile
{
    /**
     * @return the country hosting the nodes, null when left to infer
     */
    Country location();

    /**
     * @return the expected operational lifespan of the hardware, null when left to the default
     */
    Lifetime lifespan();
}
