package tech.illuin.wombat.module.scaphandre.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.module.scaphandre.ScaphandreBareServerProfile;
import tech.illuin.wombat.module.scaphandre.ScaphandreSettings;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileInference;
import tech.illuin.wombat.module.kubernetes_api.profile.ProfileInferenceException;
import tech.illuin.wombat.module.scaphandre.ScaphandreInferredProfile;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;

/**
 * Infers the profile of Scaphandre assets declaring an inferred one, on each call: kubernetes-api's inference sizes the
 * nodes after their capacity, which kube-state-metrics exports to Prometheus. Scaphandre tells nothing more about the
 * hardware.
 * <p>
 * Its nodes are bare servers whatever they run on, Scaphandre reading RAPL: nodes of a known cloud instance type are
 * sized after their capacity too.
 */
public final class ScaphandreProfileResolver implements WombatProfileResolver
{
    private final ClusterInventory inventory;
    private final KubernetesProfileInference inference;

    /**
     * @param selector label matchers added to the series selector, none when null
     */
    public ScaphandreProfileResolver(PrometheusClient client, String selector)
    {
        this(new ScaphandreClusterInventory(client, selector), new KubernetesProfileInference(false));
    }

    public ScaphandreProfileResolver(ClusterInventory inventory, KubernetesProfileInference inference)
    {
        this.inventory = inventory;
        this.inference = inference;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof ScaphandreSettings;
    }

    /**
     * @param declared the {@link ScaphandreInferredProfile} the asset declares
     * @return the profile inferred within the namespaces of {@code settings}
     */
    @Override
    public ResolvedProfile resolve(AssetIdentity identity, InferableProfile declared, Settings settings) throws ProfileInferenceException
    {
        ResolvedProfile resolved = this.inference.infer(this.inventory, ((ScaphandreSettings) settings).namespaces(), (ScaphandreInferredProfile) declared);
        // A bare server, the inference ruling out cloud instances
        BareServerProfile sized = (BareServerProfile) resolved.profile();
        return new ResolvedProfile(
            new ScaphandreBareServerProfile(sized.location(), sized.lifespan(), sized.cpu(), sized.ram(), sized.ssd(), sized.hdd(), sized.gpu(), sized.nodeCount()),
            resolved.origin(),
            resolved.warnings()
        );
    }
}
