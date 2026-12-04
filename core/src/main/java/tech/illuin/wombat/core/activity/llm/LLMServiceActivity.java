package tech.illuin.wombat.core.activity.llm;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

/**
 * @param spend what the service cost over the range, as its source reports it; {@link Money#NONE} when it reports none
 */
public record LLMServiceActivity(
    ModelProviderId provider,
    ModelId model,
    Country location,
    TokenUsage tokens,
    double requestCount,
    Money spend
) {
    public LLMServiceActivity
    {
        tokens = tokens != null ? tokens : TokenUsage.NONE;
        spend = spend != null ? spend : Money.NONE;
    }
}
