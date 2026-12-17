package tech.illuin.wombat.module.llm_openrouter.activity;

import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.Asset;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.term.InMemoryTermResolver;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterSettings;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterProfile;
import tech.illuin.wombat.module.llm_openrouter.connector.OpenRouterClient;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsQuery;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsQuery.Filter;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse.Metadata;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse.Result;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse.Row;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class LLMOpenRouterActivityResolverTest
{
    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");
    private static final String SONNET = "anthropic/claude-4.5-sonnet-20250929";
    private static final String QWEN = "qwen/qwen3-32b-04-28";
    private static final TimeRange THREE_HOURS = new TimeRange(START, START.plusSeconds(3 * 3600), Duration.ofHours(1));

    private final OpenRouterClient client = mock(OpenRouterClient.class);
    private final LLMOpenRouterResolverFixture fixture = new LLMOpenRouterResolverFixture(this.client);
    /* OpenRouter's referential, listing the two models of the fixture */
    private final TermResolver listing = new InMemoryTermResolver().feed(List.of(Referential.of(
        LLMOpenRouterModule.VOCABULARY,
        () -> ModelId.of(LLMOpenRouterModule.VOCABULARY, SONNET),
        () -> ModelId.of(LLMOpenRouterModule.VOCABULARY, QWEN)
    )));
    private final LLMOpenRouterActivityResolver resolver = new LLMOpenRouterActivityResolver(this.client, this.listing);

    @Test
    void readsTheTokensAndRequestsOfEachModel() throws WombatActivityException
    {
        this.fixture.respond(row("2026-12-01T00:00:00.000Z", SONNET, 182_000, 120_000, 9_400, 37), row("2026-12-01T00:00:00.000Z", QWEN, 1_000, 0, 200, 4));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        LLMServiceActivity sonnet = data.services().get(SONNET);
        assertEquals(ModelProviderId.of(LLMOpenRouterModule.VOCABULARY, "anthropic"), sonnet.provider());
        assertEquals(ModelId.of(LLMOpenRouterModule.VOCABULARY, SONNET), sonnet.model());
        assertEquals(FRANCE, sonnet.location());
        assertEquals(TokenUsage.of(INPUT, 182_000).with(CACHED_INPUT, 120_000).with(OUTPUT, 9_400), sonnet.tokens());
        assertEquals(37.0, sonnet.requestCount());
        assertEquals(ModelProviderId.of(LLMOpenRouterModule.VOCABULARY, "qwen"), data.services().get(QWEN).provider());
    }

    @Test
    void namesTheAuthorOfAMovingAliasWithoutItsTilde() throws WombatActivityException
    {
        this.fixture.respond(row("2026-12-01T00:00:00.000Z", "~google/gemini-carbon-latest", 10, 0, 10, 1));
        Asset unscoped = asset(new LLMOpenRouterProfile(null, null, null, null));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(unscoped.identity(), Versioned.of(unscoped.profile()), Versioned.of(unscoped.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        assertEquals(ModelProviderId.of(LLMOpenRouterModule.VOCABULARY, "google"), data.services().get("~google/gemini-carbon-latest").provider());
    }

    @Test
    void tellsTheTrafficOfAVariantApartFromItsModel() throws WombatActivityException
    {
        this.fixture.respond(row("2026-12-01T00:00:00.000Z", SONNET, 100, 0, 10, 1), batch("2026-12-01T00:00:00.000Z", SONNET, 200, 0, 20, 2));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        assertEquals(Set.of(SONNET, SONNET + ":batch"), data.services().keySet());
        LLMServiceActivity batch = data.services().get(SONNET + ":batch");
        assertEquals(ModelId.of(LLMOpenRouterModule.VOCABULARY, SONNET + ":batch"), batch.model());
        assertEquals(ModelProviderId.of(LLMOpenRouterModule.VOCABULARY, "anthropic"), batch.provider());
        assertEquals(TokenUsage.of(INPUT, 200).with(CACHED_INPUT, 0).with(OUTPUT, 20), batch.tokens());
    }

    @Test
    void readsWhatEachModelAndVariantCost_andNothingWhenNotServed() throws WombatActivityException
    {
        this.fixture.respond(
            spent("2026-12-01T00:00:00.000Z", SONNET, null, "0.25"), spent("2026-12-01T00:30:00.000Z", SONNET, null, "0.5"),
            spent("2026-12-01T00:00:00.000Z", SONNET, "batch", "0.1"),
            row("2026-12-01T00:00:00.000Z", QWEN, 10, 0, 10, 1)
        );

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        assertEquals(Money.of(0.75, "USD"), data.services().get(SONNET).spend());
        assertEquals(Money.of(0.1, "USD"), data.services().get(SONNET + ":batch").spend());
        assertEquals(Money.NONE, data.services().get(QWEN).spend());
    }

    @Test
    void keepsTheVariantsOfAProfileModel_andOnlyItselfOfAProfileVariant() throws WombatActivityException
    {
        this.fixture.respond(
            row("2026-12-01T00:00:00.000Z", SONNET, 10, 0, 10, 1), batch("2026-12-01T00:00:00.000Z", SONNET, 10, 0, 10, 1),
            row("2026-12-01T00:00:00.000Z", QWEN, 10, 0, 10, 1), batch("2026-12-01T00:00:00.000Z", QWEN, 10, 0, 10, 1)
        );
        Asset scoped = asset(new LLMOpenRouterProfile(null, List.of(ModelId.of(LLMOpenRouterModule.VOCABULARY, SONNET), ModelId.of(LLMOpenRouterModule.VOCABULARY, QWEN + ":batch")), null, null));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(scoped.identity(), Versioned.of(scoped.profile()), Versioned.of(scoped.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        assertEquals(Set.of(SONNET, SONNET + ":batch", QWEN + ":batch"), data.services().keySet());
        assertEquals(List.of(Filter.in("model", List.of(SONNET, QWEN))), this.fixture.queries().getFirst().filters());
    }

    @Test
    void keepsOnlyTheServicesTheFilterKeeps_queryingTheirModels() throws WombatActivityException
    {
        this.fixture.respond(row("2026-12-01T00:00:00.000Z", SONNET, 10, 0, 10, 1), batch("2026-12-01T00:00:00.000Z", SONNET, 10, 0, 10, 1));
        Asset unscoped = asset(new LLMOpenRouterProfile(null, null, null, null));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(unscoped.identity(), Versioned.of(unscoped.profile()), Versioned.of(unscoped.settings()), THREE_HOURS, keeping(SONNET + ":batch")).orElseThrow().activity().getFirst();

        assertEquals(Set.of(SONNET + ":batch"), data.services().keySet());
        assertEquals(List.of(Filter.in("model", List.of(SONNET))), this.fixture.queries().getFirst().filters());
    }

    @Test
    void sendsTheMetricsTheModelDimensionTheRangeAndTheProfileFilters() throws WombatActivityException
    {
        this.fixture.respond();

        this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null);

        AnalyticsQuery query = this.fixture.queries().getFirst();
        assertEquals(List.of("tokens_prompt", "cached_tokens", "tokens_completion", "request_count", "total_usage"), query.metrics());
        assertEquals(List.of("model", "variant"), query.dimensions());
        assertEquals(List.of(Filter.in("model", List.of(SONNET, QWEN)), Filter.in("workspace", List.of("prod")), Filter.in("api_key_id", List.of("key-1"))), query.filters());
        assertEquals(new AnalyticsQuery.TimeRange("2026-12-01T00:00:00Z", "2026-12-01T03:00:00Z"), query.timeRange());
        assertEquals("hour", query.granularity());
        assertEquals(10_000, query.limit());
    }

    @Test
    void sendsNoFilterWhenTheProfileHasNone() throws WombatActivityException
    {
        this.fixture.respond();
        Asset unscoped = asset(new LLMOpenRouterProfile(null, null, null, null));

        this.resolver.resolve(unscoped.identity(), Versioned.of(unscoped.profile()), Versioned.of(unscoped.settings()), THREE_HOURS, null);

        assertEquals(List.of(), this.fixture.queries().getFirst().filters());
    }

    /* A model written in another vocabulary is queried as the permaslug OpenRouter lists under its key; one it lists under none is left out */
    @Test
    void queriesTheProfileModelsResolvedIntoPermaslugs() throws WombatActivityException
    {
        this.fixture.respond();
        Asset written = asset(new LLMOpenRouterProfile(null, List.of(ModelId.of(SONNET), ModelId.of("openrouter:" + QWEN), ModelId.of("mistral/unlisted")), null, null));

        this.resolver.resolve(written.identity(), Versioned.of(written.profile()), Versioned.of(written.settings()), THREE_HOURS, null);

        assertEquals(List.of(Filter.in("model", List.of(SONNET, QWEN))), this.fixture.queries().getFirst().filters());
    }

    /* Left unscoped, it would query every model */
    @Test
    void queriesNothingWhenOpenRouterListsNoModelOfTheProfile() throws WombatActivityException
    {
        Asset unlisted = asset(new LLMOpenRouterProfile(null, List.of(ModelId.of("mistral/unlisted")), null, null));

        assertTrue(this.resolver.resolve(unlisted.identity(), Versioned.of(unlisted.profile()), Versioned.of(unlisted.settings()), THREE_HOURS, null).isEmpty());
        verifyNoInteractions(this.client);
    }

    @Test
    void queriesTheServicesTheFilterKeeps_withinThoseOfTheProfile() throws WombatActivityException
    {
        this.fixture.respond();
        Asset unscoped = asset(new LLMOpenRouterProfile(null, null, null, null));
        Asset scoped = asset(new LLMOpenRouterProfile(null, List.of(ModelId.of(LLMOpenRouterModule.VOCABULARY, SONNET), ModelId.of(LLMOpenRouterModule.VOCABULARY, QWEN)), null, null));

        this.resolver.resolve(unscoped.identity(), Versioned.of(unscoped.profile()), Versioned.of(unscoped.settings()), THREE_HOURS, keeping(QWEN));
        this.resolver.resolve(scoped.identity(), Versioned.of(scoped.profile()), Versioned.of(scoped.settings()), THREE_HOURS, keeping(QWEN, "mistral/unlisted"));

        assertEquals(
            List.of(List.of(Filter.in("model", List.of(QWEN))), List.of(Filter.in("model", List.of(QWEN)))),
            this.fixture.queries().stream().map(AnalyticsQuery::filters).toList()
        );
    }

    @Test
    void queriesNothingWhenTheFilterKeepsNoModelOfTheProfile() throws WombatActivityException
    {
        assertTrue(this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, keeping("mistral/unlisted")).isEmpty());
        verifyNoInteractions(this.client);
    }

    @Test
    void usesDailyBucketsForADailyResolutionAndHourlyOtherwise() throws WombatActivityException
    {
        this.fixture.respond();

        this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(START, START.plus(Duration.ofDays(2)), Duration.ofDays(1)), null);
        this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(START, START.plus(Duration.ofDays(2)), Duration.ofHours(6)), null);

        assertEquals(List.of("day", "hour"), this.fixture.queries().stream().map(AnalyticsQuery::granularity).toList());
    }

    @Test
    void usesHourlyBucketsForDaysNotStartingAtMidnightUtc() throws WombatActivityException
    {
        this.fixture.respond();
        Instant start = START.plus(Duration.ofHours(23));

        this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(start, start.plus(Duration.ofDays(2)), Duration.ofDays(1)), null);

        assertEquals(List.of("hour"), this.fixture.queries().stream().map(AnalyticsQuery::granularity).toList());
    }

    @Test
    void readsARangeOfOneSlotWhateverItsStart() throws WombatActivityException
    {
        this.fixture.respond(row("2026-12-01T00:00:00.000Z", SONNET, 10, 0, 10, 1));
        Instant start = START.plusSeconds(30);

        AssetActivity activity = this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(start, start.plus(Duration.ofMinutes(90)), null), null).orElseThrow();

        assertEquals(1, activity.activity().size());
        assertEquals(List.of("hour"), this.fixture.queries().stream().map(AnalyticsQuery::granularity).toList());
    }

    @Test
    void usesMinuteBucketsForSlotsOfMinutes() throws WombatActivityException
    {
        this.fixture.respond();
        Instant start = START.plus(Duration.ofMinutes(20));

        this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(START, START.plus(Duration.ofHours(1)), Duration.ofMinutes(15)), null);
        this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(start, start.plus(Duration.ofHours(3)), Duration.ofHours(1)), null);

        assertEquals(List.of("minute", "minute"), this.fixture.queries().stream().map(AnalyticsQuery::granularity).toList());
    }

    @Test
    void refusesSlotsMinuteBucketsDoNotFallWholeInto()
    {
        Instant start = START.plusSeconds(30);

        assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(START, START.plus(Duration.ofMinutes(2)), Duration.ofSeconds(30)), null));
        assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(start, start.plus(Duration.ofHours(3)), Duration.ofHours(1)), null));
        verifyNoInteractions(this.client);
    }

    @Test
    void readsADailyBucketServedAsADate() throws WombatActivityException
    {
        this.fixture.respond(row("2026-12-02", SONNET, 10, 0, 10, 1));

        AssetActivity activity = this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(START, START.plus(Duration.ofDays(3)), Duration.ofDays(1)), null).orElseThrow();

        assertEquals(1, activity.activity().size());
        assertEquals(START.plus(Duration.ofDays(1)), activity.activity().getFirst().range().start());
    }

    /* Raw generations, which hourly buckets read, are served 31 days at a time at most */
    @Test
    void queriesARangeLongerThan31DaysInWindowsOf31DaysAtMost() throws WombatActivityException
    {
        this.fixture.respond();

        this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), new TimeRange(START, START.plus(Duration.ofDays(70)), Duration.ofDays(1)), null);

        assertEquals(
            List.of(
                new AnalyticsQuery.TimeRange("2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z"),
                new AnalyticsQuery.TimeRange("2027-01-01T00:00:00Z", "2027-02-01T00:00:00Z"),
                new AnalyticsQuery.TimeRange("2027-02-01T00:00:00Z", "2027-02-09T00:00:00Z")
            ),
            this.fixture.queries().stream().map(AnalyticsQuery::timeRange).toList()
        );
    }

    @Test
    void halvesATruncatedWindowOnBucketBoundariesAndAddsUpItsHalves() throws WombatActivityException
    {
        TimeRange fourHours = new TimeRange(START, START.plusSeconds(4 * 3600), Duration.ofHours(4));
        when(this.client.query(any())).thenAnswer(invocation -> {
            AnalyticsQuery query = invocation.getArgument(0);
            if (query.timeRange().end().equals("2026-12-01T04:00:00Z") && query.timeRange().start().equals("2026-12-01T00:00:00Z"))
                return response(true);
            if (query.timeRange().start().equals("2026-12-01T00:00:00Z"))
                return response(false, row("2026-12-01T01:00:00.000Z", SONNET, 100, 0, 10, 1));
            return response(false, row("2026-12-01T03:00:00.000Z", SONNET, 200, 0, 20, 2));
        });

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), fourHours, null).orElseThrow().activity().getFirst();

        assertEquals(TokenUsage.of(INPUT, 300).with(CACHED_INPUT, 0).with(OUTPUT, 30), data.services().get(SONNET).tokens());
        assertEquals(3.0, data.services().get(SONNET).requestCount());
        assertEquals(
            List.of(
                new AnalyticsQuery.TimeRange("2026-12-01T00:00:00Z", "2026-12-01T04:00:00Z"),
                new AnalyticsQuery.TimeRange("2026-12-01T00:00:00Z", "2026-12-01T02:00:00Z"),
                new AnalyticsQuery.TimeRange("2026-12-01T02:00:00Z", "2026-12-01T04:00:00Z")
            ),
            this.fixture.queries().stream().map(AnalyticsQuery::timeRange).toList()
        );
    }

    @Test
    void failsWhenASingleBucketIsStillTruncated()
    {
        when(this.client.query(any())).thenReturn(response(true));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null));

        assertTrue(e.getMessage().contains("truncate"), e.getMessage());
    }

    @Test
    void producesOneActivityPerResolutionSlot() throws WombatActivityException
    {
        this.fixture.respond(
            row("2026-12-01T00:00:00.000Z", SONNET, 100, 0, 10, 1),
            row("2026-12-01T02:00:00.000Z", SONNET, 200, 0, 20, 2),
            row("2026-12-01T02:00:00.000Z", QWEN, 50, 0, 5, 1)
        );

        AssetActivity activity = this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null).orElseThrow();

        assertEquals(this.fixture.asset.identity(), activity.assetIdentity());
        assertEquals(2, activity.activity().size());
        assertEquals(new TimeRange(START, START.plusSeconds(3600), Duration.ofHours(1)), activity.activity().getFirst().range());
        assertEquals(Set.of(SONNET, QWEN), ((LLMActivityData) activity.activity().get(1)).services().keySet());
    }

    @Test
    void returnsEmptyWhenThereIsNoTraffic() throws WombatActivityException
    {
        this.fixture.respond();

        assertTrue(this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null).isEmpty());
    }

    @Test
    void namesTheManagementKeyWhenTheKeyIsRefused()
    {
        Request request = Request.create(Request.HttpMethod.POST, "https://openrouter.ai/api/v1/analytics/query", Map.of(), null, StandardCharsets.UTF_8, null);
        Response forbidden = Response.builder().request(request).status(403).headers(Map.of())
            .body("{\"error\":{\"code\":403,\"message\":\"Only management keys can perform this operation\"}}", StandardCharsets.UTF_8)
            .build();
        when(this.client.query(any())).thenThrow(FeignException.errorStatus("OpenRouterClient#query", forbidden));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null));

        assertTrue(e.getMessage().contains("management key"), e.getMessage());
    }

    @Test
    void wrapsAnUnboundManagementKey()
    {
        when(this.client.query(any())).thenThrow(new MissingSecretException("OPENROUTER_MANAGEMENT_KEY"));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.fixture.asset.identity(), Versioned.of(this.fixture.asset.profile()), Versioned.of(this.fixture.asset.settings()), THREE_HOURS, null));

        assertInstanceOf(MissingSecretException.class, e.getCause());
    }

    private static Row row(String bucket, String model, long prompt, long cached, long completion, long requests)
    {
        return new Row(bucket, model, null, prompt, cached, completion, requests, null);
    }

    private static Row spent(String bucket, String model, String variant, String usd)
    {
        return new Row(bucket, model, variant, 10, 0, 10, 1, new BigDecimal(usd));
    }

    private static Row batch(String bucket, String model, long prompt, long cached, long completion, long requests)
    {
        return new Row(bucket, model, "batch", prompt, cached, completion, requests, null);
    }

    private static AnalyticsResponse response(boolean truncated, Row... rows)
    {
        return new AnalyticsResponse(new Result(List.of(rows), new Metadata(truncated)));
    }

    private static AssetFilter keeping(String... serviceIds)
    {
        return new AssetFilter(new AssetFilter.Environment("prod", Set.of(new AssetFilter.Asset("openrouter", Set.of(serviceIds)))));
    }

    private static Asset asset(LLMOpenRouterProfile profile)
    {
        return Asset.of(AssetIdentity.of("openrouter", "prod", LLMOpenRouterModule.TYPE), LLMOpenRouterModule.TYPE, profile, new LLMOpenRouterSettings(null, null, SecretKey.of("OPENROUTER_MANAGEMENT_KEY")));
    }

    /** An asset scoped by every filter, and a client answering every query alike while recording them */
    private static final class LLMOpenRouterResolverFixture
    {
        private final OpenRouterClient client;
        private final Asset asset = asset(new LLMOpenRouterProfile(FRANCE, List.of(ModelId.of(LLMOpenRouterModule.VOCABULARY, SONNET), ModelId.of(LLMOpenRouterModule.VOCABULARY, QWEN)), List.of("prod"), List.of("key-1")));

        private LLMOpenRouterResolverFixture(OpenRouterClient client)
        {
            this.client = client;
        }

        private void respond(Row... rows)
        {
            when(this.client.query(any())).thenReturn(response(false, rows));
        }

        private List<AnalyticsQuery> queries()
        {
            ArgumentCaptor<AnalyticsQuery> captor = ArgumentCaptor.forClass(AnalyticsQuery.class);
            verify(this.client, atLeastOnce()).query(captor.capture());
            return captor.getAllValues();
        }
    }
}
