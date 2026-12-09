package tech.illuin.wombat.module.kubernetes_metrics.cost;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.module.AssetVersions;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.cost.commons.AssetCost;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;

import java.util.List;

/**
 * The cost of Kubernetes containers as their sources report it: a container costs the spend its activity carries. An
 * activity with none has no cost, with a warning.
 */
public class KubernetesSpendCostResolver implements WombatEvaluationResolver
{
    private final AssetVersions versions;

    /**
     * @param versions tells the type of the assets evaluated: this resolver serves the whole family
     */
    public KubernetesSpendCostResolver(AssetVersions versions)
    {
        this.versions = versions;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.type().family() == ServiceFamily.KUBERNETES_CONTAINER;
    }

    @Override
    public AssetEvaluation resolve(AssetIdentity identity, AssetProfile profile, ActivityData activity)
    {
        AssetType type = this.versions.type(identity);
        KubernetesActivityData kubernetesActivity = (KubernetesActivityData) activity;

        List<ServiceCost> serviceCosts = kubernetesActivity.spend().entrySet().stream()
            .<ServiceCost>map(spend -> new KubernetesSpendServiceCost(spend.getKey(), type, profile, spend.getValue()))
            .toList();
        List<String> warnings = serviceCosts.isEmpty()
            ? List.of("The sources of asset " + identity.id() + " report no spend: it has no cost")
            : List.of();

        Money cost = Money.sum(serviceCosts.stream().map(ServiceCost::cost).toList());
        return new AssetCost(identity, cost, serviceCosts, activity.range(), warnings);
    }
}
