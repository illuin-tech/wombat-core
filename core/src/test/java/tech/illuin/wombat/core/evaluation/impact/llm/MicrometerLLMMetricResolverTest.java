package tech.illuin.wombat.core.evaluation.impact.llm;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenKind;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.core.source.persistence.WombatPersistenceException;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.LLMMapper;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.MappedMicrometerMetricPersister;

import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

class MicrometerLLMMetricResolverTest
{
    private MeterRegistry registry;
    private MicrometerLLMMetricResolver resolver;

    private static final TimeRange HOUR = new TimeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(3600));

    @BeforeEach
    void setUp()
    {
        this.registry = new SimpleMeterRegistry();
        this.resolver = new MicrometerLLMMetricResolver(this.registry);
    }

    @Test
    void serviceActivitiesPerBucket_mapsAndAggregatesServiceActivities()
    {
        recordLLMMetric("asset-1", "service-1", ModelProviderId.of("mistralai"), "mistral-large", "FRA", 100, 2);
        recordLLMMetric("asset-1", "service-2", ModelProviderId.of("openai"), "gpt-4o", "USA", 250, 5);

        Map<String, LLMServiceActivity> activities = this.resolver.serviceActivitiesPerBucket(HOUR, "asset-1").getOrDefault(0L, Map.of());
        assertEquals(2, activities.size());

        LLMServiceActivity activity1 = activities.get("service-1");
        assertEquals(ModelProviderId.of("mistralai"), activity1.provider());
        assertEquals(ModelId.of("mistral-large"), activity1.model());
        assertEquals(Country.FRANCE, activity1.location());
        assertEquals(TokenUsage.of(OUTPUT, 100), activity1.tokens());
        assertEquals(2.0, activity1.requestCount());

        LLMServiceActivity activity2 = activities.get("service-2");
        assertEquals(ModelProviderId.of("openai"), activity2.provider());
        assertEquals(ModelId.of("gpt-4o"), activity2.model());
        assertEquals(Country.US, activity2.location());
        assertEquals(TokenUsage.of(OUTPUT, 250), activity2.tokens());
        assertEquals(5.0, activity2.requestCount());
    }

    @Test
    void serviceActivitiesPerBucket_withMissingServiceTag_ignoresGroup()
    {
        Tags tagsWithoutService = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, "asset-1",
            TAG_ASSET_TYPE, "llm",
            TAG_LLM_PROVIDER, "openai",
            TAG_LLM_MODEL, "gpt-4o",
            TAG_LLM_LOCATION, "USA"
        );
        DistributionSummary.builder(METRIC_LLM_TOKENS).tags(tagsWithoutService).tag(TAG_LLM_TOKEN_KIND, OUTPUT.name()).register(this.registry).record(100.0);

        Map<String, LLMServiceActivity> activities = this.resolver.serviceActivitiesPerBucket(HOUR, "asset-1").getOrDefault(0L, Map.of());
        assertTrue(activities.isEmpty());
    }

    @Test
    void serviceActivitiesPerBucket_withInvalidCountryCode_handlesNullLocation()
    {
        Tags tags = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, "asset-1",
            TAG_ASSET_TYPE, "llm",
            TAG_SERVICE, "service-1",
            TAG_LLM_PROVIDER, "openai",
            TAG_LLM_MODEL, "gpt-4o",
            TAG_LLM_LOCATION, "UNKNOWN_CODE"
        );
        DistributionSummary.builder(METRIC_LLM_TOKENS).tags(tags).tag(TAG_LLM_TOKEN_KIND, OUTPUT.name()).register(this.registry).record(150.0);
        DistributionSummary.builder(METRIC_LLM_REQUEST_COUNT).tags(tags).register(this.registry).record(3.0);

        Map<String, LLMServiceActivity> activities = this.resolver.serviceActivitiesPerBucket(HOUR, "asset-1").getOrDefault(0L, Map.of());
        assertEquals(1, activities.size());

        LLMServiceActivity activity = activities.get("service-1");
        assertEquals(ModelProviderId.of("openai"), activity.provider());
        assertEquals(ModelId.of("gpt-4o"), activity.model());
        org.junit.jupiter.api.Assertions.assertNull(activity.location());
        assertEquals(TokenUsage.of(OUTPUT, 150), activity.tokens());
        assertEquals(3.0, activity.requestCount());
    }

    @Test
    void serviceActivitiesPerBucket_mergesMultipleRecordsForSameService()
    {
        recordLLMMetric("asset-1", "service-1", ModelProviderId.of("openai"), "gpt-4o", "USA", 100, 2);
        recordLLMMetric("asset-1", "service-1", ModelProviderId.of("openai"), "gpt-4o", "USA", 150, 3);

        Map<String, LLMServiceActivity> activities = this.resolver.serviceActivitiesPerBucket(HOUR, "asset-1").getOrDefault(0L, Map.of());
        assertEquals(1, activities.size());

        LLMServiceActivity activity = activities.get("service-1");
        assertEquals(ModelProviderId.of("openai"), activity.provider());
        assertEquals(ModelId.of("gpt-4o"), activity.model());
        assertEquals(Country.US, activity.location());
        assertEquals(TokenUsage.of(OUTPUT, 250), activity.tokens());
        assertEquals(5.0, activity.requestCount());
    }

    @Test
    void serviceActivitiesPerBucket_foldsTheKindsOfAServiceIntoOneUsage()
    {
        recordLLMMetric("asset-1", "service-1", ModelProviderId.of("openai"), "gpt-4o", "USA", 100, 2);
        recordTokens("asset-1", "service-1", INPUT, 5000);
        recordTokens("asset-1", "service-1", CACHED_INPUT, 4000);

        LLMServiceActivity activity = this.resolver.serviceActivitiesPerBucket(HOUR, "asset-1").get(0L).get("service-1");

        assertEquals(TokenUsage.of(INPUT, 5000).with(CACHED_INPUT, 4000).with(OUTPUT, 100), activity.tokens());
        assertEquals(2.0, activity.requestCount());
    }

    @Test
    void serviceActivitiesPerBucket_emptyRegistryOrUnknownAsset_returnsEmpty()
    {
        recordLLMMetric("asset-1", "service-1", ModelProviderId.of("openai"), "gpt-4o", "USA", 100, 2);

        assertTrue(this.resolver.serviceActivitiesPerBucket(HOUR, "unknown").getOrDefault(0L, Map.of()).isEmpty());
    }

    /* Through the persister the core hands its metrics to, so that the mapper's tags and the resolver agree */
    @Test
    void serviceActivitiesPerBucket_readsTheSpendPerCurrencyAsPersisted() throws WombatPersistenceException
    {
        MappedMicrometerMetricPersister persister = new MappedMicrometerMetricPersister(this.registry, new LLMMapper());
        AssetType type = AssetType.of("tech.illuin", "wombat-module", "llm-prometheus", ActivityRegime.MEASURED, ServiceFamily.LLM);
        LLMData sample = new LLMData("chat", ModelProviderId.of("openai"), ModelId.of("gpt-4o"), Country.US, TokenUsage.of(OUTPUT, 10), 1, Money.of(0.5, "USD"));
        persister.persist(AssetIdentity.of("asset-1", "env-1", type), type, List.of(sample, sample));

        LLMServiceActivity activity = this.resolver.serviceActivitiesPerBucket(HOUR, "asset-1").get(0L).get("chat");

        assertEquals(Money.of(1.0, "USD"), activity.spend());
        assertEquals(TokenUsage.of(OUTPUT, 20), activity.tokens());
    }

    /** The registry holds a snapshot rather than a history, so every slot of the range reads the same values. */
    @Test
    void serviceActivitiesPerBucket_repeatsTheSnapshotForEverySlot()
    {
        recordLLMMetric("asset-1", "service-1", ModelProviderId.of("openai"), "gpt-4o", "FRA", 100.0, 2.0);
        TimeRange range = new TimeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(2 * 3600), Duration.ofHours(1));

        Map<Long, Map<String, LLMServiceActivity>> perSlot = this.resolver.serviceActivitiesPerBucket(range, "asset-1");

        assertEquals(Set.of(0L, 3600_000L), perSlot.keySet());
        assertEquals(TokenUsage.of(OUTPUT, 100), perSlot.get(3600_000L).get("service-1").tokens());
    }

    private void recordTokens(String assetId, String serviceId, TokenKind kind, double tokens)
    {
        DistributionSummary.builder(METRIC_LLM_TOKENS)
            .tags(tags(assetId, serviceId, ModelProviderId.of("openai"), "gpt-4o", "USA"))
            .tag(TAG_LLM_TOKEN_KIND, kind.name())
            .register(this.registry)
            .record(tokens);
    }

    private void recordLLMMetric(String assetId, String serviceId, ModelProviderId provider, String model, String countryCode, double tokens, double requests)
    {
        Tags tags = tags(assetId, serviceId, provider, model, countryCode);

        DistributionSummary.builder(METRIC_LLM_TOKENS)
            .tags(tags)
            .tag(TAG_LLM_TOKEN_KIND, OUTPUT.name())
            .register(this.registry)
            .record(tokens);

        DistributionSummary.builder(METRIC_LLM_REQUEST_COUNT)
            .tags(tags)
            .register(this.registry)
            .record(requests);
    }

    private static Tags tags(String assetId, String serviceId, ModelProviderId provider, String model, String countryCode)
    {
        return Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, assetId,
            TAG_ASSET_TYPE, "llm",
            TAG_SERVICE, serviceId,
            TAG_LLM_PROVIDER, provider.value(),
            TAG_LLM_MODEL, model,
            TAG_LLM_LOCATION, countryCode
        );
    }
}
