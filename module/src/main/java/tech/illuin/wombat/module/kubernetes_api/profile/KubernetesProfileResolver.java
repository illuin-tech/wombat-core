package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;

/**
 * Infers the server profile of a Kubernetes asset declaring an {@link InferableServerProfile}, as the cluster is now,
 * on each call.
 */
public final class KubernetesProfileResolver implements WombatProfileResolver, AutoCloseable
{
    private final ClusterInventory inventory;
    private final KubernetesProfileInference inference;

    public KubernetesProfileResolver(ClusterInventory inventory)
    {
        this(inventory, new KubernetesProfileInference());
    }

    public KubernetesProfileResolver(ClusterInventory inventory, KubernetesProfileInference inference)
    {
        this.inventory = inventory;
        this.inference = inference;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof KubernetesAPISettings;
    }

    /**
     * @param declared the {@link InferableServerProfile} the asset declares
     * @return the profile inferred within the namespaces of {@code settings}
     */
    @Override
    public ResolvedProfile resolve(AssetIdentity identity, InferableProfile declared, Settings settings) throws ProfileInferenceException
    {
        return this.inference.infer(this.inventory, ((KubernetesAPISettings) settings).namespaces(), (InferableServerProfile) declared);
    }

    @Override
    public void close()
    {
        this.inventory.close();
    }
}
