package tech.illuin.wombat.module.llm_anthropic.activity;

import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.Asset;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicModule;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicSettings;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicProfile;
import tech.illuin.wombat.module.llm_anthropic.connector.AnthropicAdminClient;
import tech.illuin.wombat.module.llm_anthropic.connector.model.AnthropicUsageReport;
import tech.illuin.wombat.module.llm_anthropic.connector.model.AnthropicUsageReport.Bucket;
import tech.illuin.wombat.module.llm_anthropic.connector.model.AnthropicUsageReport.CacheCreation;
import tech.illuin.wombat.module.llm_anthropic.connector.model.AnthropicUsageReport.Result;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class LLMAnthropicActivityResolverTest
{
    private static final Instant START = Instant.parse("2026-10-01T00:00:00Z");
    private static final String H0 = "2026-10-01T00:00:00Z";
    private static final String H1 = "2026-10-01T01:00:00Z";
    private static final String H2 = "2026-10-01T02:00:00Z";
    private static final String H3 = "2026-10-01T03:00:00Z";
    private static final TimeRange THREE_HOURS = new TimeRange(START, START.plusSeconds(3 * 3600));

    private final AnthropicAdminClient client = mock(AnthropicAdminClient.class);
    private final Asset asset = Asset.of(AssetIdentity.of("claude", "prod", LLMAnthropicModule.TYPE), LLMAnthropicModule.TYPE, new LLMAnthropicProfile(FRANCE, 500, List.of("claude-opus-5-5"), null, null), new LLMAnthropicSettings(null, null, SecretKey.of("ANTHROPIC_ADMIN_KEY")));
    private final LLMAnthropicActivityResolver resolver = new LLMAnthropicActivityResolver(this.client);

    @Test
    void sumsOutputTokensPerModelAcrossBucketsAndPages() throws WombatActivityException
    {
        this.stubTwoPages();

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        LLMServiceActivity opus = data.services().get("claude-opus-5-5");
        assertEquals(ModelProviderId.of("anthropic:anthropic"), opus.provider());
        assertEquals(ModelId.of(LLMAnthropicModule.VOCABULARY, "claude-opus-5-5"), opus.model());
        assertEquals(FRANCE, opus.location());
        assertEquals(2500, opus.tokens().by(OUTPUT).orElseThrow());
        assertEquals(5.0, opus.requestCount());
        assertEquals(250, data.services().get("claude-haiku-5-5").tokens().by(OUTPUT).orElseThrow());
        verify(this.client, times(2)).usageReport(any(), any(), any(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void keepsOnlyTheModelsTheFilterNames() throws WombatActivityException
    {
        this.stubTwoPages();
        AssetFilter filter = new AssetFilter(new AssetFilter.Environment("prod", Set.of(new AssetFilter.Asset("claude", Set.of("claude-haiku-5-5")))));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, filter).orElseThrow().activity().getFirst();

        assertEquals(Set.of("claude-haiku-5-5"), data.services().keySet());
    }

    /* The report counts uncached, cache-creation and cache-read input apart, all three being prompt tokens */
    @Test
    void countsEveryPromptTokenAsInput_andTheCacheReadsAsCachedInput() throws WombatActivityException
    {
        when(this.client.usageReport(any(), any(), any(), anyInt(), any(), any(), any(), any())).thenReturn(new AnthropicUsageReport(
            List.of(new Bucket(H0, H1, List.of(new Result("claude-opus-5-5", 100, new CacheCreation(30, 20), 400, 50)))),
            false, null
        ));

        LLMActivityData data = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        assertEquals(TokenUsage.of(INPUT, 550).with(CACHED_INPUT, 400).with(OUTPUT, 50), data.services().get("claude-opus-5-5").tokens());
    }

    @Test
    void sendsTheRangeGroupingAndProfileFilters() throws WombatActivityException
    {
        this.stubEmpty();

        this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), new TimeRange(START, START.plusSeconds(3600)), null);

        verify(this.client).usageReport(
            "2026-10-01T00:00:00Z",
            "2026-10-01T01:00:00Z",
            "1h",
            168,
            List.of("claude-opus-5-5"),
            null,
            null,
            null
        );
    }

    @Test
    void usesDailyBucketsForADailyResolutionAndHourlyOtherwise() throws WombatActivityException
    {
        this.stubEmpty();

        this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), new TimeRange(START, START.plus(Duration.ofDays(2)), Duration.ofDays(1)), null);
        this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), new TimeRange(START, START.plus(Duration.ofDays(2)), Duration.ofHours(6)), null);

        verify(this.client).usageReport(any(), any(), eq("1d"), eq(31), any(), any(), any(), any());
        verify(this.client).usageReport(any(), any(), eq("1h"), eq(168), any(), any(), any(), any());
    }

    @Test
    void producesOneActivityPerResolutionSlotFromASingleReport() throws WombatActivityException
    {
        this.stubTwoPages();

        AssetActivity activity = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), new TimeRange(START, START.plusSeconds(3 * 3600), Duration.ofHours(1)), null).orElseThrow();

        assertEquals(this.asset.identity(), activity.assetIdentity());
        assertEquals(3, activity.activity().size());
        LLMActivityData h0 = (LLMActivityData) activity.activity().getFirst();
        assertEquals(new TimeRange(START, START.plusSeconds(3600), Duration.ofHours(1)), h0.range());
        assertEquals(1000, h0.services().get("claude-opus-5-5").tokens().by(OUTPUT).orElseThrow());
        assertEquals(250, h0.services().get("claude-haiku-5-5").tokens().by(OUTPUT).orElseThrow());
        assertEquals(Set.of("claude-opus-5-5"), ((LLMActivityData) activity.activity().get(1)).services().keySet());
        assertEquals(1000, ((LLMActivityData) activity.activity().get(2)).services().get("claude-opus-5-5").tokens().by(OUTPUT).orElseThrow());
        verify(this.client, times(2)).usageReport(any(), any(), eq("1h"), anyInt(), any(), any(), any(), any());
    }

    @Test
    void returnsEmptyWhenThereIsNoUsage() throws WombatActivityException
    {
        when(this.client.usageReport(any(), any(), any(), anyInt(), any(), any(), any(), any())).thenReturn(new AnthropicUsageReport(List.of(new Bucket(H0, H1, List.of())), false, null));

        assertTrue(this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), new TimeRange(START, START.plusSeconds(60)), null).isEmpty());
    }

    @Test
    void wrapsAnUnboundAdminKey()
    {
        when(this.client.usageReport(any(), any(), any(), anyInt(), any(), any(), any(), any()))
            .thenThrow(new MissingSecretException("ANTHROPIC_ADMIN_KEY"));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null));

        assertInstanceOf(MissingSecretException.class, e.getCause());
    }

    private void stubTwoPages()
    {
        when(this.client.usageReport(any(), any(), any(), anyInt(), any(), any(), any(), isNull())).thenReturn(new AnthropicUsageReport(
            List.of(
                new Bucket(H0, H1, List.of(new Result("claude-opus-5-5", 10, null, 0, 1000), new Result("claude-haiku-5-5", 10, null, 0, 250))),
                new Bucket(H1, H2, List.of(new Result("claude-opus-5-5", 10, null, 0, 500)))
            ),
            true, "page_2"
        ));
        when(this.client.usageReport(any(), any(), any(), anyInt(), any(), any(), any(), eq("page_2"))).thenReturn(new AnthropicUsageReport(
            List.of(new Bucket(H2, H3, List.of(new Result("claude-opus-5-5", 10, null, 0, 1000)))),
            false, null
        ));
    }

    private void stubEmpty()
    {
        when(this.client.usageReport(any(), any(), any(), anyInt(), any(), any(), any(), any())).thenReturn(new AnthropicUsageReport(List.of(), false, null));
    }
}
