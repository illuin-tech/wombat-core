package tech.illuin.wombat.module.kepler;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;

/*
 * Kepler reads hardware energy meters, which virtual machines don't expose: its nodes are bare servers, declared or
 * inferred, and never cloud instances.
 */
@JsonClassDescription("Hardware of the cluster's nodes, a bare server specification or inferred from the metrics in Prometheus")
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = KeplerBareServerProfile.class, name = "server"),
    @JsonSubTypes.Type(value = KeplerInferredProfile.class, name = "inferred")
})
public sealed interface KeplerServerProfile extends AssetProfile permits KeplerBareServerProfile, KeplerInferredProfile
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
