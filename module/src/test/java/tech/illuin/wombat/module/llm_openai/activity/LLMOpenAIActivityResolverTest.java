package tech.illuin.wombat.module.llm_openai.activity;

import feign.FeignException;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIModule;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIProfile;
import tech.illuin.wombat.module.llm_openai.LLMOpenAISettings;
import tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient;
import tech.illuin.wombat.module.llm_openai.connector.model.OpenAIUsageReport;
import tech.illuin.wombat.module.llm_openai.connector.model.OpenAIUsageReport.Bucket;
import tech.illuin.wombat.module.llm_openai.connector.model.OpenAIUsageReport.Result;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;
import static tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient.COMPLETIONS;
import static tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient.EMBEDDINGS;

class LLMOpenAIActivityResolverTest
{
    private static final Instant START = Instant.parse("2026-10-01T00:00:00Z");
    private final OpenAIUsageClient client = mock(OpenAIUsageClient.class);
    private final Asset asset = Asset.of(
        AssetIdentity.of("openai", "prod", LLMOpenAIModule.TYPE), LLMOpenAIModule.TYPE,
        new LLMOpenAIProfile(FRANCE, List.of("gpt-4o"), List.of("proj_1"), List.of("key_1")),
        new LLMOpenAISettings(null, null, SecretKey.of("OPENAI_ADMIN_KEY"))
    );
    private final LLMOpenAIActivityResolver resolver = new LLMOpenAIActivityResolver(this.client);

    @Test
    void resolvesMeasuredTokensAndRequestCountsAcrossPagesAndSlots() throws WombatActivityException
    {
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), isNull()))
            .thenReturn(new OpenAIUsageReport(
                List.of(new Bucket(START.getEpochSecond(), START.plusSeconds(3600).getEpochSecond(), List.of(new Result("gpt-4o", 0, 0L, 1000L, 5)))),
                true, "next"
            ));
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), eq("next")))
            .thenReturn(new OpenAIUsageReport(
                List.of(new Bucket(START.plusSeconds(3600).getEpochSecond(), START.plusSeconds(7200).getEpochSecond(), List.of(new Result("gpt-4o", 0, 0L, 500L, 2)))),
                false, null
            ));

        AssetActivity activity = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(7200), Duration.ofHours(1)), null).orElseThrow();

        assertEquals(2, activity.activity().size());
        LLMActivityData first = (LLMActivityData) activity.activity().getFirst();
        assertEquals(LLMOpenAIModule.PROVIDER, first.services().get("gpt-4o").provider());
        assertEquals(FRANCE, first.services().get("gpt-4o").location());
        assertEquals(1000, first.services().get("gpt-4o").tokens().by(OUTPUT).orElseThrow());
        assertEquals(5.0, first.services().get("gpt-4o").requestCount());
        LLMActivityData second = (LLMActivityData) activity.activity().get(1);
        assertEquals(500, second.services().get("gpt-4o").tokens().by(OUTPUT).orElseThrow());
        assertEquals(2.0, second.services().get("gpt-4o").requestCount());
        verify(this.client, times(2)).usage(eq(COMPLETIONS), anyLong(), anyLong(), eq("1h"), eq(168), any(), any(), any(), any());
    }

    @Test
    void sendsUnixRangeAndProfileFilters() throws WombatActivityException
    {
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any()))
            .thenReturn(new OpenAIUsageReport(List.of(), false, null));

        this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(3600)), null);

        verify(this.client).usage(
            COMPLETIONS, START.getEpochSecond(), START.plusSeconds(3600).getEpochSecond(), "1h", 168,
            List.of("gpt-4o"), List.of("proj_1"), List.of("key_1"), null
        );
    }

    @Test
    void queriesEachProfileVersionOverItsOwnSlots() throws WombatActivityException
    {
        Instant change = START.plusSeconds(3600);
        Instant end = START.plusSeconds(7200);
        Profile latest = new LLMOpenAIProfile(Country.US, null, List.of("proj_2"), null);
        Versioned<Profile> versions = new Versioned<>(latest, List.of(
            new Versioned.Version<>(new TimeRange(START, change), this.asset.profile()),
            new Versioned.Version<>(new TimeRange(change, end), latest)
        ));
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any())).thenAnswer(call -> new OpenAIUsageReport(
            List.of(new Bucket(call.getArgument(1), call.getArgument(2), List.of(new Result("gpt-4o", 0, 0L, 100L, 1)))), false, null
        ));

        AssetActivity activity = this.resolver.resolve(this.asset.identity(), versions, this.asset.settings(), new TimeRange(START, end, Duration.ofHours(1)), null).orElseThrow();

        verify(this.client).usage(COMPLETIONS, START.getEpochSecond(), change.getEpochSecond(), "1h", 168, List.of("gpt-4o"), List.of("proj_1"), List.of("key_1"), null);
        verify(this.client).usage(COMPLETIONS, change.getEpochSecond(), end.getEpochSecond(), "1h", 168, null, List.of("proj_2"), null, null);
        assertEquals(List.of(FRANCE, Country.US), activity.activity().stream()
            .map(data -> ((LLMActivityData) data).services().get("gpt-4o").location())
            .toList());
    }

    @Test
    void sumsTheBucketsOfASlotPerModel() throws WombatActivityException
    {
        long start = START.getEpochSecond();
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any())).thenReturn(new OpenAIUsageReport(
            List.of(
                new Bucket(start, start + 3600, List.of(new Result("gpt-4o", 0, 0L, 1000L, 5), new Result("gpt-4o-mini", 0, 0L, 250L, 2))),
                new Bucket(start + 3600, start + 7200, List.of(new Result("gpt-4o", 0, 0L, 500L, 3)))
            ),
            false, null
        ));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(7200)), null).orElseThrow().activity().getFirst();

        assertEquals(1500, data.services().get("gpt-4o").tokens().by(OUTPUT).orElseThrow());
        assertEquals(8.0, data.services().get("gpt-4o").requestCount());
        assertEquals(250, data.services().get("gpt-4o-mini").tokens().by(OUTPUT).orElseThrow());
    }

    @Test
    void countsInputCachedInputAndOutputTokens() throws WombatActivityException
    {
        long start = START.getEpochSecond();
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any())).thenReturn(new OpenAIUsageReport(
            List.of(
                new Bucket(start, start + 3600, List.of(new Result("gpt-4o", 1000, 800L, 500L, 5))),
                new Bucket(start + 3600, start + 7200, List.of(new Result("gpt-4o", 200, 0L, 50L, 1)))
            ),
            false, null
        ));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(7200)), null).orElseThrow().activity().getFirst();

        assertEquals(TokenUsage.of(INPUT, 1200).with(CACHED_INPUT, 800).with(OUTPUT, 550), data.services().get("gpt-4o").tokens());
    }

    @Test
    void countsEmbeddingsNextToCompletionsWithoutOutputTokens() throws WombatActivityException
    {
        long start = START.getEpochSecond();
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any())).thenReturn(new OpenAIUsageReport(
            List.of(new Bucket(start, start + 3600, List.of(new Result("gpt-4o", 1000, 800L, 500L, 5)))), false, null
        ));
        when(this.client.usage(eq(EMBEDDINGS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), isNull())).thenReturn(new OpenAIUsageReport(
            List.of(new Bucket(start, start + 3600, List.of(new Result("text-embedding-3-small", 200, null, null, 2)))), true, "next"
        ));
        when(this.client.usage(eq(EMBEDDINGS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), eq("next"))).thenReturn(new OpenAIUsageReport(
            List.of(new Bucket(start + 3600, start + 7200, List.of(new Result("text-embedding-3-small", 100, null, null, 1)))), false, null
        ));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(7200)), null).orElseThrow().activity().getFirst();

        assertEquals(Set.of("gpt-4o", "text-embedding-3-small"), data.services().keySet());
        assertEquals(TokenUsage.of(INPUT, 300), data.services().get("text-embedding-3-small").tokens());
        assertEquals(3.0, data.services().get("text-embedding-3-small").requestCount());
        verify(this.client).usage(EMBEDDINGS, start, start + 7200, "1h", 168, List.of("gpt-4o"), List.of("proj_1"), List.of("key_1"), null);
    }

    @Test
    void keepsOnlyTheModelsTheFilterNames() throws WombatActivityException
    {
        long start = START.getEpochSecond();
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any())).thenReturn(new OpenAIUsageReport(
            List.of(new Bucket(start, start + 3600, List.of(new Result("gpt-4o", 0, 0L, 1000L, 5), new Result("gpt-4o-mini", 0, 0L, 250L, 2)))),
            false, null
        ));
        AssetFilter filter = new AssetFilter(new AssetFilter.Environment("prod", Set.of(new AssetFilter.Asset("openai", Set.of("gpt-4o-mini")))));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(3600)), filter).orElseThrow().activity().getFirst();

        assertEquals(Set.of("gpt-4o-mini"), data.services().keySet());
    }

    @Test
    void usesDailyBucketsForADailyResolutionAndHourlyOtherwise() throws WombatActivityException
    {
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any()))
            .thenReturn(new OpenAIUsageReport(List.of(), false, null));

        this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plus(Duration.ofDays(2)), Duration.ofDays(1)), null);
        this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plus(Duration.ofDays(2)), Duration.ofHours(6)), null);

        verify(this.client).usage(eq(COMPLETIONS), anyLong(), anyLong(), eq("1d"), eq(31), any(), any(), any(), any());
        verify(this.client).usage(eq(COMPLETIONS), anyLong(), anyLong(), eq("1h"), eq(168), any(), any(), any(), any());
    }

    @Test
    void sendsNoFilterWhenTheProfileScopesNothing() throws WombatActivityException
    {
        Asset unscoped = Asset.of(
            AssetIdentity.of("openai", "prod", LLMOpenAIModule.TYPE), LLMOpenAIModule.TYPE,
            new LLMOpenAIProfile(FRANCE, null, null, null),
            new LLMOpenAISettings(null, null, SecretKey.of("OPENAI_ADMIN_KEY"))
        );
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any()))
            .thenReturn(new OpenAIUsageReport(List.of(), false, null));

        new LLMOpenAIActivityResolver(this.client).resolve(unscoped.identity(), Versioned.of(unscoped.profile()), unscoped.settings(), new TimeRange(START, START.plusSeconds(3600)), null);

        verify(this.client).usage(eq(COMPLETIONS), anyLong(), anyLong(), eq("1h"), eq(168), isNull(), isNull(), isNull(), isNull());
    }

    @Test
    void returnsEmptyWhenThereIsNoUsage() throws WombatActivityException
    {
        long start = START.getEpochSecond();
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any())).thenReturn(new OpenAIUsageReport(
            List.of(new Bucket(start, start + 3600, List.of()), new Bucket(start + 3600, start + 7200, null)), false, null
        ));

        assertTrue(this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(7200)), null).isEmpty());
    }

    @Test
    void wrapsAFailedUsageRequest()
    {
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any()))
            .thenThrow(FeignException.errorStatus("usage", feign.Response.builder()
                .request(feign.Request.create(feign.Request.HttpMethod.GET, "https://api.openai.com", java.util.Map.of(), null, null, null))
                .status(403).reason("Forbidden").headers(java.util.Map.of()).build()));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(3600)), null));

        assertInstanceOf(FeignException.class, e.getCause());
    }

    @Test
    void wrapsAMissingAdminKey()
    {
        when(this.client.usage(eq(COMPLETIONS), anyLong(), anyLong(), anyString(), anyInt(), any(), any(), any(), any()))
            .thenThrow(new MissingSecretException("OPENAI_ADMIN_KEY"));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), this.asset.settings(), new TimeRange(START, START.plusSeconds(3600)), null));

        assertInstanceOf(MissingSecretException.class, e.getCause());
    }
}
