package tech.illuin.wombat.module.llm_metrics.cost;

import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;

/**
 * What an LLM service cost, as its source reports it.
 */
public record LLMSpendServiceCost(
    String serviceId,
    AssetType assetType,
    Profile profile,
    Money cost
) implements ServiceCost {}
