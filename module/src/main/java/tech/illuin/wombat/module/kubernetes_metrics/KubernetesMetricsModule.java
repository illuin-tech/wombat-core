package tech.illuin.wombat.module.kubernetes_metrics;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.module.kubernetes_metrics.activity.KubernetesActivityResolver;
import tech.illuin.wombat.module.kubernetes_metrics.cost.KubernetesSpendCostResolver;

import java.util.Optional;

/**
 * Resolves the activity of the Kubernetes assets whose metrics are sourced, from the metric store they were persisted to,
 * and the cost of Kubernetes assets from the spend their activity carries.
 */
public class KubernetesMetricsModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "kubernetes-metrics", ServiceFamily.KUBERNETES_CONTAINER);

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Resolves the activity of Kubernetes assets from persisted metrics sourced for them: CPU usage, container shares, locations, measured power and spend.

            It serves every asset of the family whose own module resolves no activity, typically sourced ones such as `kubernetes-api` or `kepler`. It also prices every asset of the family at the spend its activity carries, unless another module prices it first.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/kubernetes-metrics)\
            """);
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> new KubernetesActivityResolver(services.metrics().kubernetes(), services.versions()));
    }

    @Override
    public Optional<ProcessorFactory<WombatEvaluationResolver>> costResolver()
    {
        return Optional.of((services, asset) -> new KubernetesSpendCostResolver(services.versions()));
    }
}
