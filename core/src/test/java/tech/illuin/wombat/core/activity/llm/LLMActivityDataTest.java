package tech.illuin.wombat.core.activity.llm;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class LLMActivityDataTest
{
    private static final TimeRange RANGE = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));

    @Test
    void multiServiceActivityData_computesTotalsCorrectly()
    {
        LLMServiceActivity s1 = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(INPUT, 8000).with(OUTPUT, 500), 10.0, Money.of(0.25, "USD"));
        LLMServiceActivity s2 = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 1500), 30.0, Money.of(0.5, "USD").plus(Money.of(1, "EUR")));

        LLMActivityData activityData = new LLMActivityData(
            ActivityRegime.MODELED,
            Set.of("mistral-large", "gpt-4o"),
            RANGE,
            Map.of("mistral-large", s1, "gpt-4o", s2)
        );

        assertEquals(ServiceFamily.LLM, activityData.family());
        assertEquals(TokenUsage.of(INPUT, 8000).with(OUTPUT, 2000), activityData.tokens());
        assertEquals(40.0, activityData.requestCount());
        assertEquals(Money.of(0.75, "USD").plus(Money.of(1, "EUR")), activityData.spend());
        assertEquals(2, activityData.services().size());
        assertEquals(Set.of("mistral-large", "gpt-4o"), activityData.serviceIds());
    }

    @Test
    void legacyConstructor_createsDefaultServiceActivity()
    {
        LLMActivityData activityData = new LLMActivityData(
            ActivityRegime.MEASURED,
            "model-1",
            RANGE,
            ModelProviderId.of("mistralai"),
            ModelId.of("mistral-large"),
            FRANCE,
            TokenUsage.of(OUTPUT, 1234),
            5,
            Money.NONE
        );

        assertEquals(TokenUsage.of(OUTPUT, 1234), activityData.tokens());
        assertEquals(5.0, activityData.requestCount());
        assertEquals(1, activityData.services().size());
    }
}
