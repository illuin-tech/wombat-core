package tech.illuin.wombat.module.llm_metrics.activity;

import tech.illuin.wombat.core.asset.Versioned;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

@ExtendWith(MockitoExtension.class)
class LLMActivityResolverTest
{
    @Mock
    private LLMMetricResolver metricResolver;

    @Mock
    private Asset asset;

    @Mock
    private AssetFilter filter;

    private LLMActivityResolver resolver;

    private final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private final Instant END = Instant.parse("2026-01-01T02:00:00Z");
    private final Duration RESOLUTION = Duration.ofHours(1);
    private final String ASSET_ID = "llm-asset-1";
    private final AssetType TYPE = type(ServiceFamily.LLM);
    private final AssetIdentity IDENTITY = AssetIdentity.of(ASSET_ID, "env-1", TYPE.name());

    @BeforeEach
    void setUp()
    {
        resolver = new LLMActivityResolver(metricResolver, TYPE);
        lenient().when(asset.type()).thenReturn(TYPE);
    }

    @Test
    void accept_whenLLMFamily_returnsTrue()
    {

        assertTrue(resolver.accept(asset));
    }

    @Test
    void accept_whenNotLLMFamily_returnsFalse()
    {
        Arrays.stream(ServiceFamily.values())
            .filter(family -> family != ServiceFamily.LLM)
            .forEach(family -> {
                when(asset.type()).thenReturn(type(family));
                assertFalse(resolver.accept(asset));
            });
    }

    @Test
    void resolve_whenAllSlotsHaveNoActivities_returnsEmpty() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION);
        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.serviceActivitiesPerBucket(any(), eq(ASSET_ID))).thenReturn(Map.of());

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter);

        assertTrue(result.isEmpty());
    }

    @Test
    void resolve_whenActivitiesAvailable_producesActivityDataPerTimeSlot() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION); // 2 slots: 00:00-01:00, 01:00-02:00
        Instant mid = START.plus(RESOLUTION);
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(mid);
        long t2 = toEpochMs(END);

        when(asset.identity()).thenReturn(IDENTITY);
        when(filter.filterServiceIds(asset.identity())).thenReturn(Set.of("mistral-large", "gpt-4o"));

        LLMServiceActivity s1 = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(OUTPUT, 500L), 10.0, Money.NONE);
        LLMServiceActivity s2 = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 1500L), 30.0, Money.NONE);
        when(metricResolver.serviceActivitiesPerBucket(range, ASSET_ID)).thenReturn(Map.of(
            t0, Map.of("mistral-large", s1),
            t1, Map.of("gpt-4o", s2)
        ));

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter);

        assertTrue(result.isPresent());
        AssetActivity assetActivity = result.get();
        assertEquals(asset.identity(), assetActivity.assetIdentity());
        assertEquals(2, assetActivity.activity().size());

        // Verify Slot 1
        LLMActivityData data1 = (LLMActivityData) assetActivity.activity().getFirst();
        assertEquals(START, data1.range().start());
        assertEquals(mid, data1.range().end());
        assertEquals(ActivityRegime.MODELED, data1.regime());
        assertEquals(Set.of("mistral-large"), data1.services().keySet());
        assertEquals(1, data1.services().size());
        assertEquals(500L, data1.tokens().by(OUTPUT).orElseThrow());
        assertEquals(10.0, data1.requestCount());

        // Verify Slot 2
        LLMActivityData data2 = (LLMActivityData) assetActivity.activity().get(1);
        assertEquals(mid, data2.range().start());
        assertEquals(END, data2.range().end());
        assertEquals(ActivityRegime.MODELED, data2.regime());
        assertEquals(Set.of("gpt-4o"), data2.services().keySet());
        assertEquals(1, data2.services().size());
        assertEquals(1500L, data2.tokens().by(OUTPUT).orElseThrow());
        assertEquals(30.0, data2.requestCount());
    }

    @Test
    void resolve_whenSomeSlotsLackActivities_omitsEmptySlotsOnly() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION); // 2 slots
        Instant mid = START.plus(RESOLUTION);
        long t0 = toEpochMs(START);
        long t2 = toEpochMs(END);

        when(asset.identity()).thenReturn(IDENTITY);

        LLMServiceActivity activity = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(OUTPUT, 500L), 10.0, Money.NONE);
        when(metricResolver.serviceActivitiesPerBucket(range, ASSET_ID)).thenReturn(Map.of(t0, Map.of("mistral-large", activity)));

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);

        assertTrue(result.isPresent());
        assertEquals(1, result.get().activity().size());

        LLMActivityData data = (LLMActivityData) result.get().activity().getFirst();
        assertEquals(START, data.range().start());
        assertEquals(mid, data.range().end());
        assertEquals(500L, data.tokens().by(OUTPUT).orElseThrow());
    }

    @Test
    void resolve_whenFilterIsNull_keepsEveryService() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION); // 1 slot
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(START.plus(RESOLUTION));

        when(asset.identity()).thenReturn(IDENTITY);

        LLMServiceActivity s1 = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(OUTPUT, 500L), 10.0, Money.NONE);
        LLMServiceActivity s2 = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 1500L), 30.0, Money.NONE);
        Map<String, LLMServiceActivity> reported = Map.of("svc-1", s1, "svc-2", s2);

        when(metricResolver.serviceActivitiesPerBucket(range, ASSET_ID)).thenReturn(Map.of(t0, reported));

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);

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
        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION);
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(START.plus(RESOLUTION));

        when(asset.identity()).thenReturn(IDENTITY);
        when(filter.filterServiceIds(asset.identity())).thenReturn(Set.of("matched-by-key", "gpt-4o"));

        // Match 1: key is in filter ("matched-by-key")
        LLMServiceActivity s1 = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("other-model"), FRANCE, TokenUsage.of(OUTPUT, 100L), 2.0, Money.NONE);

        // Match 2: model is in filter ("gpt-4o")
        LLMServiceActivity s2 = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 200L), 4.0, Money.NONE);

        // No match: neither key nor model is in filter
        LLMServiceActivity s3 = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("unrelated-model"), FRANCE, TokenUsage.of(OUTPUT, 300L), 6.0, Money.NONE);

        Map<String, LLMServiceActivity> reported = Map.of(
            "matched-by-key", s1,
            "arbitrary-key", s2,
            "unrelated-key", s3
        );

        when(metricResolver.serviceActivitiesPerBucket(range, ASSET_ID)).thenReturn(Map.of(t0, reported));

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter);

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
        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION);
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(START.plus(RESOLUTION));

        when(asset.identity()).thenReturn(IDENTITY);
        when(filter.filterServiceIds(asset.identity())).thenReturn(Set.of("non-existent-filter"));

        LLMServiceActivity s1 = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(OUTPUT, 500L), 10.0, Money.NONE);
        when(metricResolver.serviceActivitiesPerBucket(range, ASSET_ID)).thenReturn(Map.of(t0, Map.of("svc-1", s1)));

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter);

        assertTrue(result.isEmpty());
    }

    @Test
    void resolve_ignoresBucketsBeyondTheLastFullSlot() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END.plus(Duration.ofMinutes(30)), RESOLUTION); // 2 full slots, the trailing half hour is dropped
        long t0 = toEpochMs(START);
        long t2 = toEpochMs(END);

        when(asset.identity()).thenReturn(IDENTITY);

        LLMServiceActivity activity = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(OUTPUT, 500L), 10.0, Money.NONE);
        when(metricResolver.serviceActivitiesPerBucket(range, ASSET_ID)).thenReturn(Map.of(
            t0, Map.of("mistral-large", activity),
            t2, Map.of("mistral-large", activity)
        ));

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);

        assertEquals(1, result.orElseThrow().activity().size());
        assertEquals(START, result.get().activity().getFirst().range().start());
        verify(metricResolver, times(1)).serviceActivitiesPerBucket(any(), anyString());
    }

    private static AssetType type(ServiceFamily family)
    {
        return AssetType.of("test", "asset", ActivityRegime.MODELED, family);
    }
}
