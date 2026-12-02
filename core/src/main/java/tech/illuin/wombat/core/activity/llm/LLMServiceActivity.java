package tech.illuin.wombat.core.activity.llm;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;

public record LLMServiceActivity(
    ModelProviderId provider,
    ModelId model,
    Country location,
    TokenUsage tokens,
    double requestCount
) {
    public LLMServiceActivity
    {
        tokens = tokens != null ? tokens : TokenUsage.NONE;
    }
}
