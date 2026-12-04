package tech.illuin.wombat.module.models_dev.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.models_dev.ModelsDevModule;
import tech.illuin.wombat.module.models_dev.connector.ModelsDevClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelsDevReferentialTest
{
    /*
     * As the catalog serves it, trimmed: the same model under two providers' own ids, a snapshot the catalog has not
     * linked to a canonical id, and a model served by a gateway under its lab's canonical id.
     */
    private static final String CATALOG = """
        {
          "anthropic": {"id": "anthropic", "name": "Anthropic", "models": {
            "claude-opus-4-5": {"id": "claude-opus-4-5", "cost": {"input": 5, "output": 25}, "canonical_model_id": "anthropic/claude-opus-4-5"},
            "claude-opus-4-5-20251101": {"id": "claude-opus-4-5-20251101", "cost": {"input": 5, "output": 25}}
          }},
          "amazon-bedrock": {"id": "amazon-bedrock", "name": "Amazon Bedrock", "models": {
            "us.anthropic.claude-opus-4-5": {"id": "us.anthropic.claude-opus-4-5", "canonical_model_id": "anthropic/claude-opus-4-5"},
            "anthropic.claude-haiku-4-5": {"id": "anthropic.claude-haiku-4-5", "canonical_model_id": "anthropic/claude-haiku-4-5"}
          }},
          "huggingface": {"id": "huggingface", "name": "Hugging Face", "models": {
            "openai/gpt-oss-120b": {"id": "openai/gpt-oss-120b", "canonical_model_id": "openai/gpt-oss-120b"}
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
    void terms_areNoneWhenTheCatalogCannotBeFetched()
    {
        ModelsDevReferential referential = new ModelsDevReferential(ModelsDevClientConfig.create("https://models.dev/", null, (request, options) ->
            respond(request, 503, "")
        ));

        assertTrue(referential.entries().stream().map(TermEntry::term).toList().isEmpty());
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
