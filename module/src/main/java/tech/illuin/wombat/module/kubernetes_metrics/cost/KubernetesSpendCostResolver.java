package tech.illuin.wombat.module.kubernetes_metrics.cost;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.cost.commons.AssetCost;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;

import java.util.List;
import java.util.Set;

/**
 * The cost of Kubernetes containers as their sources report it: a container costs the spend its activity carries. An
 * activity with none has no cost, with a warning.
 */
public class KubernetesSpendCostResolver implements WombatEvaluationResolver
{
    @Override
    public boolean accept(Asset asset)
    {
        return asset.type().family() == ServiceFamily.KUBERNETES_CONTAINER;
    }

    @Override
    public AssetEvaluation resolve(Asset asset, AssetProfile profile, ActivityData activity)
    {
        KubernetesActivityData kubernetesActivity = (KubernetesActivityData) activity;
        Set<String> serviceFilter = kubernetesActivity.serviceIds();

        List<ServiceCost> serviceCosts = kubernetesActivity.spend().entrySet().stream()
            .filter(spend -> serviceFilter == null || serviceFilter.isEmpty() || serviceFilter.contains(spend.getKey()))
            .<ServiceCost>map(spend -> new KubernetesSpendServiceCost(spend.getKey(), asset.type(), profile, spend.getValue()))
            .toList();
        List<String> warnings = serviceCosts.isEmpty()
            ? List.of("The sources of asset " + asset.identity().id() + " report no spend: it has no cost")
            : List.of();

        Money cost = Money.sum(serviceCosts.stream().map(ServiceCost::cost).toList());
        return new AssetCost(asset.identity(), cost, serviceCosts, activity.range(), warnings);
    }
}
