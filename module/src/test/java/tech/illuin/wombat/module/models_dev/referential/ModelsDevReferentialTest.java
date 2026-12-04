package tech.illuin.wombat.module.models_dev.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.models_dev.ModelsDevModule;
import tech.illuin.wombat.module.models_dev.connector.ModelsDevClientConfig;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.items;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.price;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;
import static tech.illuin.wombat.core.term.MetadataValue.timestamp;

class ModelsDevReferentialTest
{
    /*
     * As the catalog serves it, trimmed:
     * - claude-opus-4-5, served by its lab and by Bedrock with a smaller output limit and a higher price;
     * - claude-haiku-4-5, served by Bedrock, and by its lab under an entry the catalog has not linked to it;
     * - a snapshot the catalog has not linked to a canonical id;
     * - gpt-oss-120b, served by three providers but not its lab, two of which give the same context window.
     */
    private static final String CATALOG = """
        {
          "anthropic": {"id": "anthropic", "name": "Anthropic", "models": {
            "claude-opus-4-5": {
              "id": "claude-opus-4-5", "name": "Claude Opus 4.5", "family": "claude-opus", "release_date": "2025-11-24", "open_weights": false, "reasoning": true,
              "modalities": {"input": ["text", "image", "pdf"], "output": ["text"]}, "limit": {"context": 200000, "output": 64000},
              "cost": {"input": 5, "output": 25, "cache_read": 0.5, "cache_write": 6.25}, "tool_call": true, "canonical_model_id": "anthropic/claude-opus-4-5"
            },
            "claude-opus-4-5-20251101": {"id": "claude-opus-4-5-20251101", "cost": {"input": 5, "output": 25}},
            "claude-haiku-4-5": {"id": "claude-haiku-4-5", "name": "Claude Haiku 4.5", "cost": {"input": 1, "output": 5}}
          }},
          "amazon-bedrock": {"id": "amazon-bedrock", "name": "Amazon Bedrock", "models": {
            "us.anthropic.claude-opus-4-5": {
              "id": "us.anthropic.claude-opus-4-5", "name": "Claude Opus 4.5 (US)", "family": "claude-opus", "release_date": "2025-11-24", "open_weights": false, "reasoning": true,
              "modalities": {"input": ["text", "image"], "output": ["text"]}, "limit": {"context": 200000, "output": 32000},
              "cost": {"input": 5.5, "output": 27.5}, "canonical_model_id": "anthropic/claude-opus-4-5"
            },
            "anthropic.claude-haiku-4-5": {"id": "anthropic.claude-haiku-4-5", "name": "Claude Haiku 4.5 (Bedrock)", "cost": {"input": 1.1, "output": 5.5}, "canonical_model_id": "anthropic/claude-haiku-4-5"}
          }},
          "huggingface": {"id": "huggingface", "name": "Hugging Face", "models": {
            "openai/gpt-oss-120b": {"id": "openai/gpt-oss-120b", "release_date": "2025-08", "open_weights": true, "limit": {"context": 131072}, "cost": {"input": 0.1, "output": 0.5}, "canonical_model_id": "openai/gpt-oss-120b"}
          }},
          "groq": {"id": "groq", "name": "Groq", "models": {
            "openai/gpt-oss-120b": {"id": "openai/gpt-oss-120b", "release_date": "2025-08", "open_weights": true, "limit": {"context": 65536}, "canonical_model_id": "openai/gpt-oss-120b"}
          }},
          "deepinfra": {"id": "deepinfra", "name": "DeepInfra", "models": {
            "gpt-oss-120b": {"id": "gpt-oss-120b", "release_date": "2025-08", "open_weights": true, "limit": {"context": 65536}, "canonical_model_id": "openai/gpt-oss-120b"}
          }}
        }
        """;

    @Test
    void terms_listEachLabFollowedByItsCanonicalModels()
    {
        List<String> requested = new ArrayList<>();
        ModelsDevReferential referential = new ModelsDevReferential(ModelsDevClientConfig.create("https://models.dev/", null, (request, options) -> {
            requested.add(request.url());
            return respond(request, 200, CATALOG);
        }));

        List<Term> terms = referential.entries().stream().map(TermEntry::term).toList();

        assertEquals(ModelsDevModule.VOCABULARY, referential.vocabulary());
        assertEquals(
            List.of("modelsdev:anthropic", "modelsdev:anthropic/claude-haiku-4-5", "modelsdev:anthropic/claude-opus-4-5", "modelsdev:openai", "modelsdev:openai/gpt-oss-120b"),
            terms.stream().map(Term::value).toList()
        );
        assertInstanceOf(ModelProviderId.class, terms.get(0));
        assertInstanceOf(ModelId.class, terms.get(1));
        assertEquals(List.of("https://models.dev/api.json"), requested);
    }

    @Test
    void entries_takeTheLabsOwnFiguresWhenItServesTheModel()
    {
        Map<String, TermEntry> entries = entries();

        TermEntry opus = entries.get("modelsdev:anthropic/claude-opus-4-5");
        assertEquals("Claude Opus 4.5", opus.name());
        assertEquals(
            Map.ofEntries(
                entry("provider-id", term(ModelProviderId.of(ModelsDevModule.VOCABULARY, "anthropic"))),
                entry("provider-model-id", text("claude-opus-4-5")),
                entry("model-family", text("claude-opus")),
                entry("release-date", timestamp(Instant.parse("2025-11-24T00:00:00Z"))),
                entry("open-weights", flag(false)),
                entry("reasoning", flag(true)),
                entry("input-modalities", items(List.of(text("text"), text("image"), text("pdf")))),
                entry("output-modalities", items(List.of(text("text")))),
                entry("context-length", numeric(200000, null)),
                entry("output-length", numeric(64000, null)),
                entry("input-price", usd(5)),
                entry("cached-input-price", usd(0.5)),
                entry("cache-write-price", usd(6.25)),
                entry("output-price", usd(25))
            ),
            opus.metadata()
        );
        assertEquals("Anthropic", entries.get("modelsdev:anthropic").name());

        TermEntry haiku = entries.get("modelsdev:anthropic/claude-haiku-4-5");
        assertEquals("Claude Haiku 4.5", haiku.name());
        assertEquals(usd(1), haiku.metadata().get("input-price"));
    }

    @Test
    void entries_takeWhatMostProvidersGiveWithoutPricesWhenTheLabDoesNotServeTheModel()
    {
        Map<String, TermEntry> entries = entries();

        TermEntry gptOss = entries.get("modelsdev:openai/gpt-oss-120b");
        assertEquals(numeric(65536, null), gptOss.metadata().get("context-length"));
        assertEquals(timestamp(Instant.parse("2025-08-01T00:00:00Z")), gptOss.metadata().get("release-date"));
        assertEquals(flag(true), gptOss.metadata().get("open-weights"));
        assertFalse(gptOss.metadata().containsKey("input-price"), gptOss.metadata()::toString);
        assertNull(entries.get("modelsdev:openai").name());
    }

    @Test
    void terms_areNoneWhenTheCatalogCannotBeFetched()
    {
        ModelsDevReferential referential = new ModelsDevReferential(ModelsDevClientConfig.create("https://models.dev/", null, (request, options) ->
            respond(request, 503, "")
        ));

        assertTrue(referential.entries().stream().map(TermEntry::term).toList().isEmpty());
    }

    private static Map<String, TermEntry> entries()
    {
        ModelsDevReferential referential = new ModelsDevReferential(ModelsDevClientConfig.create("https://models.dev/", null, (request, options) ->
            respond(request, 200, CATALOG)
        ));
        return referential.entries().stream().collect(Collectors.toMap(entry -> entry.term().value(), Function.identity()));
    }

    private static MetadataValue usd(double perMillionTokens)
    {
        return price(Money.of(perMillionTokens, "USD"));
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
