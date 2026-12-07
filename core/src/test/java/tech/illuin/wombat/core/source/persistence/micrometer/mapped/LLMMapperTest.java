package tech.illuin.wombat.core.source.persistence.micrometer.mapped;

import io.micrometer.core.instrument.Tag;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.MappedMicrometerMetricPersister.Value;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

class LLMMapperTest
{
    private static final AssetType TYPE_LLM = AssetType.of("tech.illuin", "wombat-module", "llm-prometheus", ActivityRegime.MEASURED, ServiceFamily.LLM);
    private static final AssetIdentity IDENTITY = AssetIdentity.of("asset-1", "env-1", TYPE_LLM);

    private final LLMMapper mapper = new LLMMapper();

    @Test
    void mapTags_includesProviderModelLocation()
    {
        LLMData data = new LLMData("service-1", ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), FRANCE, TokenUsage.of(OUTPUT, 500), 1000, Money.NONE);
        List<Tag> tags = this.mapper.mapTags(IDENTITY, TYPE_LLM, data);

        assertTrue(tags.contains(Tag.of(TAG_ENVIRONMENT, "env-1")));
        assertTrue(tags.contains(Tag.of(TAG_ASSET, "asset-1")));
        assertTrue(tags.contains(Tag.of(TAG_ASSET_TYPE, TYPE_LLM.name())));
        assertTrue(tags.contains(Tag.of(TAG_SERVICE, "service-1")));
        assertTrue(tags.contains(Tag.of(TAG_LLM_PROVIDER, "wombat:mistralai")));
        assertTrue(tags.contains(Tag.of(TAG_LLM_MODEL, "wombat:mistral-large-latest")));
        assertTrue(tags.contains(Tag.of(TAG_LLM_LOCATION, "FRA")));
    }

    @Test
    void mapValues_mapsTheRequestsAndOneTokenValuePerKind()
    {
        LLMData data = new LLMData("service-1", ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), FRANCE, TokenUsage.of(INPUT, 4000).with(OUTPUT, 500), 1000, Money.NONE);

        assertEquals(List.of(
            new Value(METRIC_LLM_REQUEST_COUNT, 1000),
            new Value(METRIC_LLM_TOKENS, 4000, List.of(Tag.of(TAG_LLM_TOKEN_KIND, "INPUT"))),
            new Value(METRIC_LLM_TOKENS, 500, List.of(Tag.of(TAG_LLM_TOKEN_KIND, "OUTPUT")))
        ), this.mapper.mapValues(data));
    }

    @Test
    void mapValues_mapsOneSpendValuePerCurrency()
    {
        LLMData data = new LLMData("service-1", ModelProviderId.of("openrouter"), ModelId.of("openrouter:qwen/qwen3-32b-04-28"), FRANCE, TokenUsage.NONE, 3, Money.of(0.5, "USD").plus(Money.of(0.2, "EUR")));

        assertEquals(List.of(
            new Value(METRIC_LLM_REQUEST_COUNT, 3),
            new Value(METRIC_LLM_SPEND, 0.2, List.of(Tag.of(TAG_CURRENCY, "EUR"))),
            new Value(METRIC_LLM_SPEND, 0.5, List.of(Tag.of(TAG_CURRENCY, "USD")))
        ), this.mapper.mapValues(data));
    }

    @Test
    void mapValues_mapsNoTokenValueForAKindNotMeasured()
    {
        LLMData data = new LLMData("service-1", ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), FRANCE, TokenUsage.NONE, 3, Money.NONE);

        assertEquals(List.of(new Value(METRIC_LLM_REQUEST_COUNT, 3)), this.mapper.mapValues(data));
    }
}
