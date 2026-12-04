package tech.illuin.wombat.core.activity.llm;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.util.Map;
import java.util.Set;

public record LLMActivityData(
    ActivityRegime regime,
    Set<String> serviceIds,
    TimeRange range,
    Map<String, LLMServiceActivity> services
) implements ActivityData
{
    public LLMActivityData(
        ActivityRegime regime,
        String serviceId,
        TimeRange range,
        ModelProviderId provider,
        ModelId model,
        Country location,
        TokenUsage tokens,
        double requestCount,
        Money spend
    ) {
        this(
            regime,
            Set.of(serviceId),
            range,
            Map.of(serviceId, new LLMServiceActivity(provider, model, location, tokens, requestCount, spend))
        );
    }

    public TokenUsage tokens()
    {
        return this.services.values().stream()
            .map(LLMServiceActivity::tokens)
            .reduce(TokenUsage.NONE, TokenUsage::plus);
    }

    public double requestCount()
    {
        return this.services.values().stream().mapToDouble(LLMServiceActivity::requestCount).sum();
    }

    /**
     * @return what the services cost, as their sources report it, per currency; {@link Money#NONE} when none reports any
     */
    public Money spend()
    {
        return Money.sum(this.services.values().stream().map(LLMServiceActivity::spend).toList());
    }

    @Override
    public ServiceFamily family()
    {
        return ServiceFamily.LLM;
    }
}
