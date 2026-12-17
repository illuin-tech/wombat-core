package tech.illuin.wombat.module.llm_vertexai.activity;

import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.Versioned;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAISettings;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIProfile;
import tech.illuin.wombat.module.llm_vertexai.connector.GoogleClient;
import tech.illuin.wombat.module.llm_vertexai.connector.model.GoogleQueryResponse;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class LLMVertexAIActivityResolverTest
{
    private static final String PROJECT = "projects/macro-theater-402700";
    private static final String BASE_FILTER = "metric.type=\"aiplatform.googleapis.com/publisher/online_serving/token_count\" AND (metric.labels.type=\"input\" OR metric.labels.type=\"output\")";
    private static final String FILTER = BASE_FILTER + " AND (resource.labels.model_user_id=\"gemini-2.5-flash\")";
    private static final String MODEL = "gemini-2.5-flash";
    private static final Instant START = Instant.parse("2026-10-06T20:00:00Z");
    private static final TimeRange THREE_HOURS = new TimeRange(START, START.plus(Duration.ofHours(3)), Duration.ofHours(1));
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final GoogleClient client = mock(GoogleClient.class);
    private final Asset asset = Asset.of(AssetIdentity.of("llm-google", "prod", LLMVertexAIModule.TYPE), LLMVertexAIModule.TYPE, new LLMVertexAIProfile(500, List.of(MODEL)), new LLMVertexAISettings("https://monitoring.googleapis.com", PROJECT, null));
    private final LLMVertexAIActivityResolver resolver = new LLMVertexAIActivityResolver(this.client);

    @Test
    void queriesTheWholeRangeOnceAlignedOnItsResolution() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("{}"));

        this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null);

        verify(this.client).query(PROJECT, FILTER, "2026-10-06T20:00:00Z", "2026-10-06T23:00:00Z", "3600s", null);
    }

    @Test
    void queriesTheScopeTheAssetHadOverTheRange_notItsCurrentOne() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("{}"));
        Versioned<Settings> moved = new Versioned<>(this.asset.settings(), List.of(new Versioned.Version<>(THREE_HOURS, scope("projects/before-the-move"))));

        new LLMVertexAIActivityResolver(this.client).resolve(this.asset.identity(), Versioned.of(this.asset.profile()), moved, THREE_HOURS, null);

        verify(this.client).query("projects/before-the-move", FILTER, "2026-10-06T20:00:00Z", "2026-10-06T23:00:00Z", "3600s", null);
    }

    @Test
    void queriesEachScopeOverTheSlotsItAppliedTo() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("{}"));
        Instant move = Instant.parse("2026-10-06T21:00:00Z");
        Versioned<Settings> moved = new Versioned<>(this.asset.settings(), List.of(
            new Versioned.Version<>(TimeRange.between(Instant.EPOCH, move), scope("projects/before-the-move")),
            new Versioned.Version<>(TimeRange.between(move, Instant.MAX), this.asset.settings())
        ));

        new LLMVertexAIActivityResolver(this.client).resolve(this.asset.identity(), Versioned.of(this.asset.profile()), moved, THREE_HOURS, null);

        verify(this.client).query("projects/before-the-move", FILTER, "2026-10-06T20:00:00Z", "2026-10-06T21:00:00Z", "3600s", null);
        verify(this.client).query(PROJECT, FILTER, "2026-10-06T21:00:00Z", "2026-10-06T23:00:00Z", "3600s", null);
    }

    private static LLMVertexAISettings scope(String resourceName)
    {
        return new LLMVertexAISettings("https://monitoring.googleapis.com", resourceName, null);
    }

    @Test
    void emitsOneActivityPerSlotWithProviderModelLocationAndRequests() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), isNull())).thenReturn(response("""
            {"timeSeries":[{"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash","location":"us-central1"}},"points":[
              {"interval":{"endTime":"2026-10-06T23:00:00Z"},"value":{"int64Value":"250"}},
              {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"1000"}}
            ]}]}
            """));

        AssetActivity activity = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null).orElseThrow();

        assertEquals(this.asset.identity(), activity.assetIdentity());
        assertEquals(3, activity.activity().size());

        LLMActivityData first = (LLMActivityData) activity.activity().getFirst();
        assertEquals(ActivityRegime.MEASURED, first.regime());
        assertEquals(new TimeRange(START, START.plus(Duration.ofHours(1)), Duration.ofHours(1)), first.range());
        assertEquals(Set.of(MODEL), first.services().keySet());
        LLMServiceActivity service = first.services().get(MODEL);
        assertEquals(ModelProviderId.of("vertexai:google"), service.provider());
        assertEquals(ModelId.of(LLMVertexAIModule.VOCABULARY, MODEL), service.model());
        assertEquals(Country.US, service.location());
        assertEquals(1000L, service.tokens().by(OUTPUT).orElseThrow());
        assertEquals(2.0d, service.requestCount());

        assertEquals(0L, ((LLMActivityData) activity.activity().get(1)).tokens().by(OUTPUT).orElseThrow());
        assertEquals(250L, ((LLMActivityData) activity.activity().get(2)).tokens().by(OUTPUT).orElseThrow());
        assertEquals(0.5d, ((LLMActivityData) activity.activity().get(2)).requestCount());
    }

    @Test
    void sumsSeriesAndFollowsPagination() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), isNull())).thenReturn(response("""
            {"timeSeries":[
              {"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash"}},"points":[{"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"100"}}]},
              {"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash"}},"points":[{"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"doubleValue":50.4}}]}
            ],"nextPageToken":"p2"}
            """));
        when(this.client.query(any(), any(), any(), any(), any(), eq("p2"))).thenReturn(response("""
            {"timeSeries":[{"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash"}},"points":[{"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"7"}}]}]}
            """));

        AssetActivity activity = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null).orElseThrow();

        assertEquals(157L, ((LLMActivityData) activity.activity().getFirst()).tokens().by(OUTPUT).orElseThrow());
        verify(this.client, times(2)).query(any(), any(), any(), any(), any(), any());
    }

    @Test
    void ignoresPointsOutsideTheRangeOrWithoutInterval() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("""
            {"timeSeries":[{"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash"}},"points":[
              {"interval":{"endTime":"2026-10-06T20:00:00Z"},"value":{"int64Value":"9"}},
              {"interval":{"endTime":"2026-10-06T23:00:01Z"},"value":{"int64Value":"9"}},
              {"value":{"int64Value":"9"}}
            ]}]}
            """));

        AssetActivity activity = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null).orElseThrow();

        activity.activity().forEach(data -> assertEquals(0L, ((LLMActivityData) data).tokens().by(OUTPUT).orElseThrow()));
    }

    @Test
    void reportsZeroActivityWhenTheClientReturnsNoResponse() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(null);

        AssetActivity activity = this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null).orElseThrow();

        assertEquals(3, activity.activity().size());
        activity.activity().forEach(data -> assertEquals(0L, ((LLMActivityData) data).tokens().by(OUTPUT).orElseThrow()));
    }

    @Test
    void skipsTheQueryWhenTheFilterExcludesTheModel() throws Exception
    {
        AssetFilter filter = new AssetFilter(new AssetFilter.Environment("prod", Set.of(new AssetFilter.Asset("llm-google", Set.of("other-model")))));

        assertTrue(this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, filter).isEmpty());
        verifyNoInteractions(this.client);
    }

    @Test
    void keepsTheModelWhenTheFilterSelectsIt() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("{}"));
        AssetFilter filter = new AssetFilter(new AssetFilter.Environment("prod", Set.of(new AssetFilter.Asset("llm-google", Set.of(MODEL)))));

        assertTrue(this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, filter).isPresent());
    }

    @Test
    void rejectsAnUnboundedRange()
    {
        TimeRange unbounded = new TimeRange(Instant.MIN, START);

        assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), unbounded, null));
        verifyNoInteractions(this.client);
    }

    @Test
    void wrapsApiFailures()
    {
        Request request = Request.create(Request.HttpMethod.GET, "/", Map.of(), null, StandardCharsets.UTF_8, null);
        when(this.client.query(any(), any(), any(), any(), any(), any()))
            .thenThrow(new FeignException.Forbidden("denied", request, null, Map.of()));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null));

        assertTrue(e.getMessage().contains("llm-google"), e.getMessage());
    }

    @Test
    void wrapsUnusableCredentials()
    {
        when(this.client.query(any(), any(), any(), any(), any(), any()))
            .thenThrow(new IllegalStateException("Unable to obtain a Google access token: no value provided for required secret GOOGLE_SA_KEY"));

        WombatActivityException e = assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null));

        assertTrue(e.getMessage().contains("GOOGLE_SA_KEY"), e.getMessage());
    }

    @Test
    void acceptsOnlyVertexAIAssets()
    {
        assertTrue(this.resolver.accept(this.asset));
        assertFalse(this.resolver.accept(mock(Asset.class)));
    }

    @Test
    void discoversModelsAndKeepsTheirUsageSeparate() throws Exception
    {
        Asset allModels = Asset.of(this.asset.identity(), LLMVertexAIModule.TYPE, new LLMVertexAIProfile(500, null), new LLMVertexAISettings(((LLMVertexAISettings) this.asset.settings()).googleUrl(), "folders/123", null));
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("""
            {"timeSeries":[
              {"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash"}},"points":[
                {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"1000"}}]},
              {"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-pro"}},"points":[
                {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"250"}}]}
            ]}
            """));

        AssetActivity activity = this.resolver.resolve(allModels.identity(), Versioned.of(allModels.profile()), Versioned.of(allModels.settings()), THREE_HOURS, null).orElseThrow();
        LLMActivityData first = (LLMActivityData) activity.activity().getFirst();

        assertEquals(Set.of(MODEL, "gemini-2.5-pro"), first.services().keySet());
        assertEquals(1000L, first.services().get(MODEL).tokens().by(OUTPUT).orElseThrow());
        assertEquals(250L, first.services().get("gemini-2.5-pro").tokens().by(OUTPUT).orElseThrow());
        verify(this.client).query("folders/123", BASE_FILTER, START.toString(), THREE_HOURS.end().toString(), "3600s", null);
    }

    @Test
    void intersectsConfiguredModelsWithRequestedServices() throws Exception
    {
        Asset multiple = Asset.of(this.asset.identity(), LLMVertexAIModule.TYPE, new LLMVertexAIProfile(500, List.of(MODEL, "gemini-2.5-pro")), new LLMVertexAISettings(((LLMVertexAISettings) this.asset.settings()).googleUrl(), "organizations/456", null));
        AssetFilter filter = new AssetFilter(new AssetFilter.Environment("prod", Set.of(new AssetFilter.Asset("llm-google", Set.of(MODEL, "other")))));
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("{}"));

        AssetActivity activity = this.resolver.resolve(multiple.identity(), Versioned.of(multiple.profile()), Versioned.of(multiple.settings()), THREE_HOURS, filter).orElseThrow();

        assertEquals(Set.of(MODEL), ((LLMActivityData) activity.activity().getFirst()).services().keySet());
        verify(this.client).query("organizations/456", FILTER, START.toString(), THREE_HOURS.end().toString(), "3600s", null);
    }

    @Test
    void escapesModelNamesInTheGeneratedFilter() throws Exception
    {
        Asset escaped = Asset.of(this.asset.identity(), LLMVertexAIModule.TYPE, new LLMVertexAIProfile(500, List.of("model\"\\name")), new LLMVertexAISettings(((LLMVertexAISettings) this.asset.settings()).googleUrl(), PROJECT, null));
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("{}"));

        this.resolver.resolve(escaped.identity(), Versioned.of(escaped.profile()), Versioned.of(escaped.settings()), THREE_HOURS, null);

        verify(this.client).query(PROJECT, BASE_FILTER + " AND (resource.labels.model_user_id=\"model\\\"\\\\name\")",
            START.toString(), THREE_HOURS.end().toString(), "3600s", null);
    }

    /* The type label tells input from output series, and a type the resolver doesn't know is left out */
    @Test
    void readsInputAndOutputTokensApart() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), isNull())).thenReturn(response("""
            {"timeSeries":[
              {"metric":{"labels":{"type":"input"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash","location":"us-central1"}},"points":[
                {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"40000"}}
              ]},
              {"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash","location":"us-central1"}},"points":[
                {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"1000"}}
              ]},
              {"metric":{"labels":{"type":"unknown"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash","location":"us-central1"}},"points":[
                {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"7"}}
              ]}
            ]}
            """));

        LLMActivityData first = (LLMActivityData) this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null).orElseThrow().activity().getFirst();

        assertEquals(TokenUsage.of(INPUT, 40000).with(OUTPUT, 1000), first.services().get(MODEL).tokens());
        assertEquals(2.0, first.services().get(MODEL).requestCount());
    }

    @Test
    void rejectsUsageWithoutModelLabels() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("""
            {"timeSeries":[{"points":[{"value":{"int64Value":"100"}}]}]}
            """));

        assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset.identity(), Versioned.of(this.asset.profile()), Versioned.of(this.asset.settings()), THREE_HOURS, null));
    }

    @Test
    void allModelsWithNoUsageProducesNoActivity() throws Exception
    {
        Asset allModels = Asset.of(this.asset.identity(), LLMVertexAIModule.TYPE, new LLMVertexAIProfile(500, List.of()), new LLMVertexAISettings(((LLMVertexAISettings) this.asset.settings()).googleUrl(), PROJECT, null));
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("{}"));

        assertTrue(this.resolver.resolve(allModels.identity(), Versioned.of(allModels.profile()), Versioned.of(allModels.settings()), THREE_HOURS, null).isEmpty());
    }

    @Test
    void resolvesDynamicLocationFromResponseLabels() throws Exception
    {
        when(this.client.query(any(), any(), any(), any(), any(), any())).thenReturn(response("""
            {"timeSeries":[
              {"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-flash","location":"europe-west9"}},"points":[
                {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"500"}}]},
              {"metric":{"labels":{"type":"output"}},"resource":{"labels":{"model_user_id":"gemini-2.5-pro","location":"unknown-region"}},"points":[
                {"interval":{"endTime":"2026-10-06T21:00:00Z"},"value":{"int64Value":"300"}}]}
            ]}
            """));

        Asset multiModelAsset = Asset.of(this.asset.identity(), LLMVertexAIModule.TYPE, new LLMVertexAIProfile(500, List.of(MODEL, "gemini-2.5-pro")), new LLMVertexAISettings(((LLMVertexAISettings) this.asset.settings()).googleUrl(), PROJECT, null));

        AssetActivity activity = this.resolver.resolve(multiModelAsset.identity(), Versioned.of(multiModelAsset.profile()), Versioned.of(multiModelAsset.settings()), THREE_HOURS, null).orElseThrow();
        LLMActivityData first = (LLMActivityData) activity.activity().getFirst();

        assertEquals(Country.FRANCE, first.services().get(MODEL).location());
        assertEquals(Country.WORLD, first.services().get("gemini-2.5-pro").location());
    }

    private static GoogleQueryResponse response(String json) throws Exception
    {
        return MAPPER.readValue(json, GoogleQueryResponse.class);
    }
}
