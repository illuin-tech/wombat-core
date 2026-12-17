package tech.illuin.wombat.module.llm_openrouter.connector;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.Secret;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterSettings;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsQuery;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsQuery.Filter;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse.Row;
import tech.illuin.wombat.module.llm_openrouter.connector.model.ModelsResponse;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OpenRouterClientTest
{
    /* Counts as strings, as the cookbook warns, next to numbers; the bucket keyed by where the query was served from; a variant's traffic */
    private static final String ANALYTICS = """
        {"data": {
          "data": [
            {"date__hour": "2026-12-01T09:00:00.000Z", "model": "anthropic/claude-4.5-sonnet-20250929", "tokens_prompt": "182000", "cached_tokens": "120000", "tokens_completion": "9400", "request_count": "37", "total_usage": 0.363},
            {"created_at__day": "2026-12-01", "model": "qwen/qwen3-32b-04-28", "variant": "batch", "tokens_prompt": 1000, "cached_tokens": null, "tokens_completion": 200, "request_count": 4, "total_usage": null}
          ],
          "metadata": {"query_time_ms": 42, "row_count": 2, "truncated": true},
          "cachedAt": 1796186836.0
        }}
        """;
    private static final String MODELS = """
        {"data": [
          {"id": "anthropic/claude-sonnet-4.5", "canonical_slug": "anthropic/claude-4.5-sonnet-20250929", "name": "Anthropic: Claude Sonnet 4.5", "hugging_face_id": "", "context_length": 1000000,
           "pricing": {"prompt": "0.000003", "completion": "0.000015", "input_cache_read": "0.0000003", "web_search": "0.01"}, "architecture": {"modality": "text+image->text"}},
          {"id": "openrouter/auto", "canonical_slug": "openrouter/auto", "name": "Auto Router", "context_length": 2000000, "pricing": {"prompt": "-1", "completion": "-1"}}
        ]}
        """;

    private static final Secret KEY = new EnvironmentSecretResolver(Map.of(EnvironmentSecretResolver.PREFIX + "OPENROUTER_MANAGEMENT_KEY", "or-management-key")::get)
        .requireAsync("OPENROUTER_MANAGEMENT_KEY");

    private static final AnalyticsQuery QUERY = new AnalyticsQuery(
        List.of("tokens_prompt"), List.of("model"), List.of(), new AnalyticsQuery.TimeRange("2026-12-01T00:00:00Z", "2026-12-02T00:00:00Z"), "hour", 10_000
    );

    private final List<Request> requests = new ArrayList<>();

    @Test
    void query_postsTheQueryAsSnakeCaseJson_withTheManagementKey_andWithoutEmptyFilters() throws Exception
    {
        OpenRouterClient client = this.client(200, ANALYTICS);

        client.query(QUERY);
        client.query(new AnalyticsQuery(
            List.of("tokens_prompt"), List.of("model"), List.of(Filter.in("workspace", List.of("prod"))), new AnalyticsQuery.TimeRange("2026-12-01T00:00:00Z", "2026-12-02T00:00:00Z"), "day", 10_000
        ));

        Request request = this.requests.getFirst();
        assertEquals("https://openrouter.ai/api/v1/analytics/query", request.url());
        assertEquals(List.of("Bearer or-management-key"), List.copyOf(request.headers().get("Authorization")));
        JsonNode body = JsonMapper.builderWithJackson2Defaults().build().readTree(request.body());
        assertEquals("2026-12-01T00:00:00Z", body.at("/time_range/start").asText());
        assertEquals("hour", body.get("granularity").asText());
        assertEquals(10_000, body.get("limit").asInt());
        assertFalse(body.has("filters"), body::toString);
        JsonNode filtered = JsonMapper.builderWithJackson2Defaults().build().readTree(this.requests.get(1).body());
        assertEquals(JsonMapper.builderWithJackson2Defaults().build().readTree("[{\"field\": \"workspace\", \"operator\": \"in\", \"value\": [\"prod\"]}]"), filtered.get("filters"));
    }

    @Test
    void query_readsCountsServedAsStringsOrNumbers_theBucketWhateverItsKey_theVariant_andTheSpend()
    {
        AnalyticsResponse response = this.client(200, ANALYTICS).query(QUERY);

        assertEquals(new Row("2026-12-01T09:00:00.000Z", "anthropic/claude-4.5-sonnet-20250929", null, 182_000, 120_000, 9_400, 37, new BigDecimal("0.363")), response.data().data().get(0));
        assertEquals(new Row("2026-12-01", "qwen/qwen3-32b-04-28", "batch", 1_000, 0, 200, 4, null), response.data().data().get(1));
        assertTrue(response.data().metadata().truncated());
    }

    @Test
    void query_failsAsForbiddenForAnInferenceKey()
    {
        OpenRouterClient client = this.client(403, "{\"error\": {\"code\": 403, \"message\": \"Only management keys can perform this operation\"}}");

        assertThrows(FeignException.Forbidden.class, () -> client.query(QUERY));
    }

    @Test
    void models_readsPricesServedAsStrings()
    {
        ModelsResponse response = this.client(200, MODELS).models();

        ModelsResponse.Model sonnet = response.data().getFirst();
        assertEquals("anthropic/claude-4.5-sonnet-20250929", sonnet.canonicalSlug());
        assertEquals(1_000_000L, sonnet.contextLength());
        assertEquals(0, new BigDecimal("0.000003").compareTo(sonnet.pricing().prompt()));
        assertEquals(0, new BigDecimal("0.0000003").compareTo(sonnet.pricing().inputCacheRead()));
        assertEquals(-1, response.data().get(1).pricing().prompt().signum());
        assertNull(response.data().get(1).pricing().inputCacheRead());
    }

    private OpenRouterClient client(int status, String body)
    {
        return OpenRouterClientConfig.create(LLMOpenRouterSettings.DEFAULT, KEY, (request, options) -> {
            this.requests.add(request);
            return Response.builder()
                .request(request)
                .status(status)
                .headers(Map.of())
                .body(body, StandardCharsets.UTF_8)
                .build();
        });
    }
}
