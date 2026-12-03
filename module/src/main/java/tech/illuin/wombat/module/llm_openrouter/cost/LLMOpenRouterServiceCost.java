package tech.illuin.wombat.module.llm_openrouter.cost;

import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;

/**
 * What an LLM service costs at OpenRouter's prices.
 *
 * @param pricedAs         the model as OpenRouter's catalog names it, whose prices were applied
 * @param inputPrice       per million uncached input tokens
 * @param cachedInputPrice per million cached input tokens
 * @param outputPrice      per million output tokens
 * @param tokens           the tokens priced
 */
public record LLMOpenRouterServiceCost(
    String serviceId,
    AssetType assetType,
    AssetProfile profile,
    Money cost,
    ModelId pricedAs,
    Money inputPrice,
    Money cachedInputPrice,
    Money outputPrice,
    TokenUsage tokens
) implements ServiceCost {}
