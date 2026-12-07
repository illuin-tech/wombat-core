package tech.illuin.wombat.module.openmodels.referential;

import feign.Client;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.openmodels.OpenModelsModule;
import tech.illuin.wombat.module.openmodels.connector.OpenModelsClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.price;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;

class OpenModelsReferentialTest
{
    /* As the API serves them, trimmed: the fields the referential does not read are ignored */
    private static final String PROVIDERS = """
        {"items": [{"id": "anthropic", "name": "Anthropic", "compatibility": "anthropic"}, {"id": "together-ai", "name": "Together AI"}],
         "pagination": {"total": 2, "page": 1, "limit": 100, "total_pages": 1}}
        """;
    private static final String ANTHROPIC = """
        {"id": "anthropic", "name": "Anthropic", "models": [
          {"model_id": "claude-sonnet-4-5", "model_name": "Claude Sonnet 4.5", "provider_model_name": "claude-sonnet-4-5-20251001", "context_window_override": null,
           "pricing": {"currency": "USD", "input_per_million": 3, "output_per_million": 15, "cache_read_per_million": 0.3, "cache_write_per_million": 3.75},
           "rate_limits": {"tokens_per_minute": null, "requests_per_minute": null}, "available_regions": ["us-east-1"]}
        ]}
        """;
    /* A deployment with a context of its own, and no cache price */
    private static final String TOGETHER = """
        {"id": "together-ai", "name": "Together AI", "models": [
          {"model_id": "deepseek-v3", "model_name": "DeepSeek V3", "provider_model_name": "deepseek-ai/DeepSeek-V3", "context_window_override": 131072,
           "pricing": {"currency": "USD", "input_per_million": 0.9, "output_per_million": 0.9}}
        ]}
        """;
    private static final String MODELS_PAGE_1 = """
        {"items": [
          {"id": "claude-sonnet-4-5", "name": "Claude Sonnet 4.5", "context_window": 200000, "parameter_count": null, "price_range": {"min": 3, "max": 15}},
          {"id": "deepseek-v3", "name": "DeepSeek V3", "context_window": 128000, "parameter_count": "671000000000", "active_parameter_count": "37000000000"}
         ],
         "pagination": {"total": 3, "page": 1, "limit": 2, "total_pages": 2}}
        """;
    private static final String MODELS_PAGE_2 = """
        {"items": [{"id": "gpt-5-4-mini", "name": "GPT-5.4 mini", "context_window": 400000}],
         "pagination": {"total": 3, "page": 2, "limit": 2, "total_pages": 2}}
        """;

    @Test
    void entries_listEachProviderFollowedByWhatItServes_thenEveryModel()
    {
        List<String> requested = new ArrayList<>();
        OpenModelsReferential referential = referential((request, options) -> {
            requested.add(request.url());
            return respond(request, 200, body(request.url(), TOGETHER, MODELS_PAGE_2));
        });

        List<TermEntry> entries = referential.entries();

        assertEquals(OpenModelsModule.VOCABULARY, referential.vocabulary());
        assertEquals(
            List.of(
                "openmodels:anthropic", "openmodels:anthropic/claude-sonnet-4-5",
                "openmodels:together-ai", "openmodels:together-ai/deepseek-v3",
                "openmodels:claude-sonnet-4-5", "openmodels:deepseek-v3", "openmodels:gpt-5-4-mini"
            ),
            entries.stream().map(entry -> entry.term().value()).toList()
        );
        assertEquals(
            List.of(
                "https://api.openmodels.run/api/providers?page=1&limit=100",
                "https://api.openmodels.run/api/providers/anthropic",
                "https://api.openmodels.run/api/providers/together-ai",
                "https://api.openmodels.run/api/models?page=1&limit=100",
                "https://api.openmodels.run/api/models?page=2&limit=100"
            ),
            requested
        );

        TermEntry provider = entry(entries, "openmodels:anthropic");
        assertInstanceOf(ModelProviderId.class, provider.term());
        assertEquals("Anthropic", provider.name());
        assertTrue(provider.metadata().isEmpty());

        TermEntry served = entry(entries, "openmodels:anthropic/claude-sonnet-4-5");
        assertInstanceOf(ModelId.class, served.term());
        assertEquals("Claude Sonnet 4.5", served.name());
        assertEquals(List.of("base-model", "base-model-relation", "provider-id", "provider-model-id", "input-price", "cached-input-price", "output-price"), List.copyOf(served.metadata().keySet()));
        assertEquals(term(ModelId.of(OpenModelsModule.VOCABULARY, "claude-sonnet-4-5")), served.metadata().get("base-model"));
        assertEquals(text("offering"), served.metadata().get("base-model-relation"));
        assertEquals(term(ModelProviderId.of(OpenModelsModule.VOCABULARY, "anthropic")), served.metadata().get("provider-id"));
        assertEquals(text("claude-sonnet-4-5-20251001"), served.metadata().get("provider-model-id"));
        assertEquals(price(Money.of(3, "USD")), served.metadata().get("input-price"));
        assertEquals(price(Money.of(0.3, "USD")), served.metadata().get("cached-input-price"));
        assertEquals(price(Money.of(15, "USD")), served.metadata().get("output-price"));

        TermEntry overridden = entry(entries, "openmodels:together-ai/deepseek-v3");
        assertEquals(numeric(131072, null), overridden.metadata().get("context-length"));
        assertTrue(!overridden.metadata().containsKey("cached-input-price"), overridden.metadata()::toString);

        assertEquals(
            Map.of("context-length", numeric(128000, null), "parameters", numeric(671000000000L, null), "active-parameters", numeric(37000000000L, null)),
            entry(entries, "openmodels:deepseek-v3").metadata()
        );
        assertEquals(Map.of("context-length", numeric(200000, null)), entry(entries, "openmodels:claude-sonnet-4-5").metadata());
        assertEquals("GPT-5.4 mini", entry(entries, "openmodels:gpt-5-4-mini").name());
    }

    @Test
    void entries_keepWhatWasReadBeforeAFailure()
    {
        OpenModelsReferential referential = referential((request, options) -> {
            if (request.url().endsWith("/providers/together-ai"))
                return respond(request, 503, "");
            if (request.url().contains("/models?page=2"))
                return respond(request, 429, "");
            return respond(request, 200, body(request.url(), "", ""));
        });

        List<String> terms = referential.entries().stream().map(entry -> entry.term().value()).toList();

        assertEquals(
            List.of("openmodels:anthropic", "openmodels:anthropic/claude-sonnet-4-5", "openmodels:together-ai", "openmodels:claude-sonnet-4-5", "openmodels:deepseek-v3"),
            terms
        );
    }

    @Test
    void entries_leaveOutPricesInWhatIsNoCurrency()
    {
        OpenModelsReferential referential = referential((request, options) ->
            respond(request, 200, body(request.url(), TOGETHER.replace("\"USD\"", "\"ZZZ\""), MODELS_PAGE_2))
        );

        TermEntry served = entry(referential.entries(), "openmodels:together-ai/deepseek-v3");

        assertEquals(List.of("base-model", "base-model-relation", "provider-id", "provider-model-id", "context-length"), List.copyOf(served.metadata().keySet()));
    }

    private static String body(String url, String together, String modelsPage2)
    {
        if (url.endsWith("/providers/anthropic"))
            return ANTHROPIC;
        if (url.endsWith("/providers/together-ai"))
            return together;
        if (url.contains("/providers?"))
            return PROVIDERS;
        return url.contains("page=1") ? MODELS_PAGE_1 : modelsPage2;
    }

    private static TermEntry entry(List<TermEntry> entries, String term)
    {
        return entries.stream()
            .filter(entry -> entry.term().value().equals(term))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no entry for " + term));
    }

    private static OpenModelsReferential referential(Client client)
    {
        return new OpenModelsReferential(OpenModelsClientConfig.create("https://api.openmodels.run/", null, client));
    }

    private static Response respond(Request request, int status, String body)
    {
        return Response.builder()
            .request(request)
            .status(status)
            .headers(Map.of())
            .body(body, StandardCharsets.UTF_8)
            .build();
    }
}
