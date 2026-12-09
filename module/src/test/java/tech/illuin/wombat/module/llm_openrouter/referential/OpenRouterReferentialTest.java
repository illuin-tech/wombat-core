package tech.illuin.wombat.module.llm_openrouter.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterSettings;
import tech.illuin.wombat.module.llm_openrouter.connector.OpenRouterClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule.VOCABULARY;
import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.price;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;

class OpenRouterReferentialTest
{
    /* As served on 2026-12-02, trimmed: a variant listed before its base, a model with a free variant only, a moving alias and a router */
    private static final String MODELS = """
        {"data": [
          {"id": "openai/gpt-6.2-astra:batch", "canonical_slug": "openai/gpt-6.2-astra-20261117", "name": "OpenAI: GPT-6.2 Astra (batch)", "context_length": 1050000,
           "pricing": {"prompt": "0.000004", "completion": "0.00002", "input_cache_read": "0.0000002"}},
          {"id": "openai/gpt-6.2-astra", "canonical_slug": "openai/gpt-6.2-astra-20261117", "name": "OpenAI: GPT-6.2 Astra", "hugging_face_id": null, "context_length": 1050000,
           "pricing": {"prompt": "0.000008", "completion": "0.00004", "input_cache_read": "0.0000004"}},
          {"id": "qwen/qwen3-32b", "canonical_slug": "qwen/qwen3-32b-04-28", "name": "Qwen: Qwen3 32B", "hugging_face_id": "Qwen/Qwen3-32B", "context_length": 131072,
           "pricing": {"prompt": "0.00000008", "completion": "0.00000028"}},
          {"id": "anthropic/claude-sonnet-4.5", "canonical_slug": "anthropic/claude-4.5-sonnet-20250929", "name": "Anthropic: Claude Sonnet 4.5", "hugging_face_id": "", "context_length": 1000000,
           "pricing": {"prompt": "0.000003", "completion": "0.000015", "input_cache_read": "0.0000003"}},
          {"id": "scaledown/toolcall:free", "canonical_slug": "scaledown/toolcall-20261201", "name": "ScaleDown: Toolcall (free)", "context_length": 1000000,
           "pricing": {"prompt": "0", "completion": "0"}},
          {"id": "~google/gemini-carbon-latest", "canonical_slug": "~google/gemini-carbon-latest", "name": "Google: Gemini Carbon Latest", "context_length": 1048576,
           "pricing": {"prompt": "0.000004", "completion": "0.00002", "input_cache_read": "0.0000002"}},
          {"id": "openai/gpt-6.2-astra-pro", "canonical_slug": "openai/gpt-6.2-astra-pro-20261117", "name": "OpenAI: GPT-6.2 Astra Pro", "context_length": 1050000,
           "pricing": {"prompt": "0.00003", "completion": "0.00018"}},
          {"id": "openrouter/auto", "canonical_slug": "openrouter/auto", "name": "Auto Router", "context_length": 2000000, "pricing": {"prompt": "-1", "completion": "-1"}}
        ]}
        """;

    @Test
    void entries_listEachAuthorFollowedByItsModels_byPermaslugAndVariant()
    {
        List<String> requested = new ArrayList<>();
        OpenRouterReferential referential = referential((request, options) -> {
            requested.add(request.url());
            return respond(request, 200, MODELS);
        });

        List<String> terms = referential.entries().stream().map(entry -> entry.term().value()).toList();

        assertEquals(VOCABULARY, referential.vocabulary());
        assertEquals(
            List.of(
                "openrouter:openai", "openrouter:openai/gpt-6.2-astra-20261117:batch", "openrouter:openai/gpt-6.2-astra-20261117", "openrouter:openai/gpt-6.2-astra-pro-20261117",
                "openrouter:qwen", "openrouter:qwen/qwen3-32b-04-28",
                "openrouter:anthropic", "openrouter:anthropic/claude-4.5-sonnet-20250929",
                "openrouter:scaledown", "openrouter:scaledown/toolcall-20261201:free",
                "openrouter:google", "openrouter:~google/gemini-carbon-latest",
                "openrouter:openrouter", "openrouter:openrouter/auto"
            ),
            terms
        );
        assertEquals(List.of("https://openrouter.ai/api/v1/models"), requested);
    }

    @Test
    void entries_describeEachModelAndVariant_withItsPricesPerMillionTokens()
    {
        Map<String, TermEntry> entries = entries(referential((request, options) -> respond(request, 200, MODELS)));

        assertEquals(TermEntry.of(ModelProviderId.of(VOCABULARY, "openai")), entries.get("openai"));
        assertEquals(
            new TermEntry(ModelId.of(VOCABULARY, "openai/gpt-6.2-astra-20261117"), "OpenAI: GPT-6.2 Astra", Map.of(
                "context-length", count(1050000), "input-price", usd(8), "cached-input-price", usd(0.4), "output-price", usd(40)
            )),
            entries.get("openai/gpt-6.2-astra-20261117")
        );
        assertEquals(
            new TermEntry(ModelId.of(VOCABULARY, "openai/gpt-6.2-astra-20261117:batch"), "OpenAI: GPT-6.2 Astra (batch)", Map.of(
                "variant", text("batch"), "base-model", term(ModelId.of(VOCABULARY, "openai/gpt-6.2-astra-20261117")), "base-model-relation", text("tier"),
                "context-length", count(1050000), "input-price", usd(4), "cached-input-price", usd(0.2), "output-price", usd(20)
            )),
            entries.get("openai/gpt-6.2-astra-20261117:batch")
        );
        assertEquals(
            Map.of("context-length", count(131072), "huggingface-id", term(ModelId.of(HuggingFaceModule.VOCABULARY, "Qwen/Qwen3-32B")), "input-price", usd(0.08), "output-price", usd(0.28)),
            entries.get("qwen/qwen3-32b-04-28").metadata()
        );
        assertFalse(entries.get("anthropic/claude-4.5-sonnet-20250929").metadata().containsKey("huggingface-id"));
        assertEquals(
            new TermEntry(ModelId.of(VOCABULARY, "scaledown/toolcall-20261201:free"), "ScaleDown: Toolcall (free)", Map.of(
                "variant", text("free"),
                "context-length", count(1000000), "input-price", usd(0), "output-price", usd(0)
            )),
            entries.get("scaledown/toolcall-20261201:free")
        );
        assertFalse(entries.containsKey("scaledown/toolcall-20261201"));
    }

    @Test
    void entries_markMovingAliasesAndRouters_leavingAVariablePriceOut()
    {
        Map<String, TermEntry> entries = entries(referential((request, options) -> respond(request, 200, MODELS)));

        assertEquals(flag(true), entries.get("~google/gemini-carbon-latest").metadata().get("moving"));
        assertEquals(Map.of("context-length", count(2000000), "router", flag(true)), entries.get("openrouter/auto").metadata());
    }

    @Test
    void entries_areNoneWhenTheCatalogCannotBeRead()
    {
        assertTrue(referential((request, options) -> respond(request, 503, "")).entries().isEmpty());
    }

    private static OpenRouterReferential referential(feign.Client client)
    {
        return new OpenRouterReferential(OpenRouterClientConfig.create(LLMOpenRouterSettings.DEFAULT, null, client));
    }

    private static Map<String, TermEntry> entries(OpenRouterReferential referential)
    {
        return referential.entries().stream().collect(Collectors.toMap(entry -> entry.term().key(), entry -> entry));
    }

    private static MetadataValue count(long value)
    {
        return numeric(value, null);
    }

    private static MetadataValue usd(double value)
    {
        return price(Money.of(value, "USD"));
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
