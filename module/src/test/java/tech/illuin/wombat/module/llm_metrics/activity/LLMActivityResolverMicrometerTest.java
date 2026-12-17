package tech.illuin.wombat.module.llm_metrics.activity;

import tech.illuin.wombat.core.asset.Versioned;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.impact.llm.MicrometerLLMMetricResolver;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

@ExtendWith(MockitoExtension.class)
class LLMActivityResolverMicrometerTest
{
    private MeterRegistry registry;
    private MicrometerLLMMetricResolver metricResolver;
    private LLMActivityResolver resolver;

    @Mock
    private Asset asset;

    @Mock
    private AssetFilter filter;

    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-01-01T02:00:00Z");
    private static final Duration RESOLUTION = Duration.ofHours(1);
    private static final String ASSET_ID = "llm-asset-1";
    private static final AssetType TYPE = type(ServiceFamily.LLM);
    private static final AssetIdentity IDENTITY = AssetIdentity.of(ASSET_ID, "env-1", TYPE.name());

    @BeforeEach
    void setUp()
    {
        this.registry = new SimpleMeterRegistry();
        this.metricResolver = new MicrometerLLMMetricResolver(this.registry);
        this.resolver = new LLMActivityResolver(this.metricResolver, TYPE);
        lenient().when(this.asset.type()).thenReturn(TYPE);
    }

    @Test
    void accept_whenLLMFamily_returnsTrue()
    {
        assertTrue(this.resolver.accept(this.asset));
    }

    @Test
    void accept_whenNotLLMFamily_returnsFalse()
    {
        Arrays.stream(ServiceFamily.values())
            .filter(family -> family != ServiceFamily.LLM)
            .forEach(family -> {
                when(this.asset.type()).thenReturn(type(family));
                assertFalse(this.resolver.accept(this.asset));
            });
    }

    @Test
    void resolve_whenRegistryEmpty_returnsEmpty() throws WombatActivityException
    {
        when(this.asset.identity()).thenReturn(IDENTITY);
        TimeRange range = new TimeRange(START, END, RESOLUTION);

        Optional<AssetActivity> result = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), range, this.filter);
        assertTrue(result.isEmpty());
    }

    @Test
    void resolve_whenTargetAssetHasNoMetrics_returnsEmpty() throws WombatActivityException
    {
        recordLLMMetric("other-asset", "service-1", ModelProviderId.of("openai"), "gpt-4o", "USA", 500, 10);
        when(this.asset.identity()).thenReturn(IDENTITY);
        TimeRange range = new TimeRange(START, END, RESOLUTION);

        Optional<AssetActivity> result = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), range, this.filter);
        assertTrue(result.isEmpty());
    }

    @Test
    void resolve_withMultipleSlots_resolvesActivityDataPerSlot() throws WombatActivityException
    {
        recordLLMMetric(ASSET_ID, "mistral-service", ModelProviderId.of("mistralai"), "mistral-large", "FRA", 500, 10);
        recordLLMMetric(ASSET_ID, "openai-service", ModelProviderId.of("openai"), "gpt-4o", "USA", 1500, 30);

        when(this.asset.identity()).thenReturn(IDENTITY);
        when(this.filter.filterServiceIds(this.asset.identity())).thenReturn(Set.of("mistral-service", "openai-service"));

        TimeRange range = new TimeRange(START, END, RESOLUTION); // 2 slots of 1 hour
        Instant mid = START.plus(RESOLUTION);

        Optional<AssetActivity> result = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), range, this.filter);

        assertTrue(result.isPresent());
        AssetActivity assetActivity = result.get();
        assertEquals(this.asset.identity(), assetActivity.assetIdentity());
        assertEquals(2, assetActivity.activity().size());

        // Validate Slot 1
        LLMActivityData data1 = (LLMActivityData) assetActivity.activity().getFirst();
        assertEquals(START, data1.range().start());
        assertEquals(mid, data1.range().end());
        assertEquals(ActivityRegime.MODELED, data1.regime());
        assertEquals(Set.of("mistral-service", "openai-service"), data1.services().keySet());
        assertEquals(2, data1.services().size());
        assertEquals(2000L, data1.tokens().by(OUTPUT).orElseThrow());
        assertEquals(40.0, data1.requestCount());

        LLMServiceActivity mistral1 = data1.services().get("mistral-service");
        assertEquals(ModelProviderId.of("mistralai"), mistral1.provider());
        assertEquals(ModelId.of("mistral-large"), mistral1.model());
        assertEquals(Country.FRANCE, mistral1.location());
        assertEquals(500L, mistral1.tokens().by(OUTPUT).orElseThrow());
        assertEquals(10.0, mistral1.requestCount());

        LLMServiceActivity openai1 = data1.services().get("openai-service");
        assertEquals(ModelProviderId.of("openai"), openai1.provider());
        assertEquals(ModelId.of("gpt-4o"), openai1.model());
        assertEquals(Country.US, openai1.location());
        assertEquals(1500L, openai1.tokens().by(OUTPUT).orElseThrow());
        assertEquals(30.0, openai1.requestCount());

        // Validate Slot 2
        LLMActivityData data2 = (LLMActivityData) assetActivity.activity().get(1);
        assertEquals(mid, data2.range().start());
        assertEquals(END, data2.range().end());
        assertEquals(ActivityRegime.MODELED, data2.regime());
        assertEquals(Set.of("mistral-service", "openai-service"), data2.services().keySet());
        assertEquals(2, data2.services().size());
        assertEquals(2000L, data2.tokens().by(OUTPUT).orElseThrow());
        assertEquals(40.0, data2.requestCount());
    }

    @Test
    void resolve_whenFilterIsNull_keepsEveryService() throws WombatActivityException
    {
        recordLLMMetric(ASSET_ID, "svc-1", ModelProviderId.of("mistralai"), "mistral-large", "FRA", 500, 10);
        recordLLMMetric(ASSET_ID, "svc-2", ModelProviderId.of("openai"), "gpt-4o", "USA", 1500, 30);

        when(this.asset.identity()).thenReturn(IDENTITY);
        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION);

        Optional<AssetActivity> result = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), range, null);

        assertTrue(result.isPresent());
        LLMActivityData data = (LLMActivityData) result.get().activity().getFirst();

        assertEquals(Set.of("svc-1", "svc-2"), data.services().keySet());
        assertEquals(2, data.services().size());
        assertEquals(2000L, data.tokens().by(OUTPUT).orElseThrow());
        assertEquals(40.0, data.requestCount());
    }

    @Test
    void resolve_whenFilterMatchesKeyOrModel_filtersCorrectly() throws WombatActivityException
    {
        recordLLMMetric(ASSET_ID, "matched-by-key", ModelProviderId.of("mistralai"), "other-model", "FRA", 100, 2);
        recordLLMMetric(ASSET_ID, "arbitrary-key", ModelProviderId.of("openai"), "gpt-4o", "USA", 200, 4);
        recordLLMMetric(ASSET_ID, "unrelated-key", ModelProviderId.of("mistralai"), "unrelated-model", "FRA", 300, 6);

        when(this.asset.identity()).thenReturn(IDENTITY);
        when(this.filter.filterServiceIds(this.asset.identity())).thenReturn(Set.of("matched-by-key", "gpt-4o"));

        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION);

        Optional<AssetActivity> result = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), range, this.filter);

        assertTrue(result.isPresent());
        LLMActivityData data = (LLMActivityData) result.get().activity().getFirst();

        assertEquals(Set.of("matched-by-key", "arbitrary-key"), data.services().keySet());
        assertEquals(2, data.services().size());
        assertTrue(data.services().containsKey("matched-by-key"));
        assertTrue(data.services().containsKey("arbitrary-key"));
        assertFalse(data.services().containsKey("unrelated-key"));
        assertEquals(300L, data.tokens().by(OUTPUT).orElseThrow()); // 100 + 200
        assertEquals(6.0, data.requestCount()); // 2.0 + 4.0
    }

    @Test
    void resolve_whenFilterExcludesAllActivities_returnsEmpty() throws WombatActivityException
    {
        recordLLMMetric(ASSET_ID, "svc-1", ModelProviderId.of("mistralai"), "mistral-large", "FRA", 500, 10);

        when(this.asset.identity()).thenReturn(IDENTITY);
        when(this.filter.filterServiceIds(this.asset.identity())).thenReturn(Set.of("non-existent-filter"));

        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION);

        Optional<AssetActivity> result = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), range, this.filter);
        assertTrue(result.isEmpty());
    }

    @Test
    void resolve_withMultipleAssetsInRegistry_isolatesTargetAssetActivities() throws WombatActivityException
    {
        recordLLMMetric(ASSET_ID, "svc-1", ModelProviderId.of("mistralai"), "mistral-large", "FRA", 500, 10);
        recordLLMMetric("other-asset", "svc-2", ModelProviderId.of("openai"), "gpt-4o", "USA", 1500, 30);

        when(this.asset.identity()).thenReturn(IDENTITY);
        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION);

        Optional<AssetActivity> result = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), range, null);

        assertTrue(result.isPresent());
        LLMActivityData data = (LLMActivityData) result.get().activity().getFirst();
        assertEquals(Set.of("svc-1"), data.services().keySet());
        assertEquals(1, data.services().size());
        assertEquals(500L, data.tokens().by(OUTPUT).orElseThrow());
        assertEquals(10.0, data.requestCount());
    }

    private void recordLLMMetric(String assetId, String serviceId, ModelProviderId provider, String model, String countryCode, double tokens, double requests)
    {
        Tags tags = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, assetId,
            TAG_ASSET_TYPE, "llm",
            TAG_SERVICE, serviceId,
            TAG_LLM_PROVIDER, provider.value(),
            TAG_LLM_MODEL, model,
            TAG_LLM_LOCATION, countryCode
        );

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

    private static AssetType type(ServiceFamily family)
    {
        return AssetType.of("test", "asset", ActivityRegime.MODELED, family);
    }
}
