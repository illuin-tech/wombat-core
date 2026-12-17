package tech.illuin.wombat.module.kubernetes_api;

import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileResolver;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.module.kubernetes_api.connector.KubernetesClientConfig;
import tech.illuin.wombat.module.kubernetes_api.connector.KubernetesClusterInventory;
import tech.illuin.wombat.module.kubernetes_api.source.KubernetesAPISource;

import java.util.Optional;

public class KubernetesAPIModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "kubernetes-api", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Sources the CPU and memory usage of a Kubernetes cluster's pods and nodes from the [Kubernetes Metrics API](https://kubernetes.io/docs/tasks/debug/debug-cluster/resource-metrics-pipeline/), through a kubeconfig or the ServiceAccount of Wombat's own pod.

            It fits live clusters, on-premises or managed (EKS, GKE, AKS…), with no metrics stack of their own. The hardware of the cluster can be declared, or inferred from its nodes.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/kubernetes-api)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(KubernetesAPIServerProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(KubernetesAPISettings.class);
    }

    @Override
    public Optional<ProcessorFactory<WombatSource>> source()
    {
        return Optional.of((services, asset) -> new KubernetesAPISource(
            KubernetesClientConfig.create(asset, services.secrets())
        ));
    }

    /**
     * Infers the profile of assets declaring an inferred one, through the kubeconfig they are polled with.
     */
    @Override
    public Optional<ProcessorFactory<WombatProfileResolver>> profileResolver()
    {
        return Optional.of((services, asset) -> new KubernetesProfileResolver(
            new KubernetesClusterInventory(() -> KubernetesClientConfig.create(asset, services.secrets())),
            services.versions()
        ));
    }
}
