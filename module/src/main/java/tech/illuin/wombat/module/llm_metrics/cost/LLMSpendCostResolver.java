package tech.illuin.wombat.module.llm_metrics.cost;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The cost of LLM services as their sources report it: a service costs the spend its activity carries. A service with
 * none is left out of the cost, with a warning.
 */
public class LLMSpendCostResolver implements WombatEvaluationResolver
{
    private final AssetVersions versions;

    /**
     * @param versions tells the type of the assets evaluated: this resolver serves the whole family
     */
    public LLMSpendCostResolver(AssetVersions versions)
    {
        this.versions = versions;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.type().family() == ServiceFamily.LLM;
    }

    @Override
    public AssetEvaluation resolve(AssetIdentity identity, AssetProfile profile, ActivityData activity)
    {
        AssetType type = this.versions.type(identity);
        LLMActivityData llmActivityData = (LLMActivityData) activity;

        List<ServiceCost> serviceCosts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Map.Entry<String, LLMServiceActivity> entry : llmActivityData.services().entrySet())
        {
            String serviceId = entry.getKey();
            LLMServiceActivity service = entry.getValue();

            if (service.spend().isEmpty())
            {
                warnings.add("The source of service " + serviceId + " reports no spend: it is left out of the cost");
                continue;
            }
            serviceCosts.add(new LLMSpendServiceCost(serviceId, type, profile, service.spend()));
        }

        Money cost = Money.sum(serviceCosts.stream().map(ServiceCost::cost).toList());
        return new AssetCost(identity, cost, serviceCosts, activity.range(), warnings);
    }
}
