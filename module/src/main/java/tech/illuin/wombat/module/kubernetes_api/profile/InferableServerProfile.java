package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;

/**
 * A server profile to infer from the cluster, with the fields the user chose to set themselves.
 */
public interface InferableServerProfile extends InferableProfile
{
    /**
     * @return the country hosting the nodes, null to read it from their cloud region, else the world
     */
    Country location();

    /**
     * @return the expected operational lifespan of the hardware, null for {@link KubernetesProfileInference#DEFAULT_LIFESPAN}
     */
    Lifetime lifespan();
}
