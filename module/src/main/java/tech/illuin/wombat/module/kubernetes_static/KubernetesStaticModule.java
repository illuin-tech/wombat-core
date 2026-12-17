package tech.illuin.wombat.module.kubernetes_static;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.module.kubernetes_static.activity.KubernetesStaticActivityResolver;

import java.util.Optional;

public class KubernetesStaticModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "kubernetes-static", ActivityRegime.MODELED, ServiceFamily.KUBERNETES_CONTAINER);

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Models the activity of a Kubernetes cluster from declared scenarios (constant load, daytime traffic, scheduled batches), with no connection to the cluster.

            It fits footprint forecasts during system design, and what-if studies such as resizing nodes or moving to another region or provider.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/kubernetes-static)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(KubernetesStaticProfile.class);
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> new KubernetesStaticActivityResolver());
    }
}
