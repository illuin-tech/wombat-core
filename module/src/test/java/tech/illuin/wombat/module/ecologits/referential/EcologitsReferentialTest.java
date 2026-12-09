package tech.illuin.wombat.module.ecologits.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.term.MetadataValue.items;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.numericRange;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;

class EcologitsReferentialTest
{
    /* As the API serves it, architecture and warnings included */
    private static final String ANTHROPIC_MODELS = """
        {"models": [
          {"provider": "anthropic", "name": "claude-sonnet-4-5", "architecture": {"type": "moe"}, "warnings": []},
          {"provider": "anthropic", "name": "claude-haiku-4-5", "architecture": {"type": "moe"}, "warnings": []}
        ]}
        """;

    /* Each shape of parameters the API serves, as of 2026-12-02 */
    private static final String HUGGINGFACE_MODELS = """
        {"models": [
          {"provider": "huggingface_hub", "name": "databricks/dolly-v1-6b", "architecture": {"type": "dense", "parameters": 6.0}, "warnings": [], "sources": [], "deployment": {"tps": null, "ttft": null}},
          {"provider": "huggingface_hub", "name": "meta-llama/dense-range", "architecture": {"type": "dense", "parameters": {"min": 70, "max": 405}}, "warnings": []},
          {"provider": "huggingface_hub", "name": "moe-range", "architecture": {"type": "moe", "parameters": {"total": 1340, "active": {"min": 134, "max": 400}}}, "warnings": [
            {"code": "model-arch-not-released", "message": "The model architecture has not been released, expect lower precision."},
            {"code": "model-arch-multimodal", "message": "The model architecture is multimodal, expect lower precision."}
          ]},
          {"provider": "huggingface_hub", "name": "mistralai/Mixtral-8x7B-v0.1", "architecture": {"type": "moe", "parameters": {"total": 46.7, "active": 12.9}}, "warnings": []},
          {"provider": "huggingface_hub", "name": "dense-int", "architecture": {"type": "dense", "parameters": 7}, "warnings": []},
          {"provider": "huggingface_hub", "name": "dense-float-range", "architecture": {"type": "dense", "parameters": {"min": 1.5, "max": 3}}, "warnings": []},
          {"provider": "huggingface_hub", "name": "no-architecture"}
        ]}
        """;

    @Test
    void entries_listEachProviderFollowedByItsModels()
    {
        List<String> requested = new ArrayList<>();
        EcologitsReferential referential = new EcologitsReferential(EcologitsClientConfig.create("https://api.ecologits.ai/", null, (request, options) -> {
            requested.add(request.url());
            return request.url().endsWith("/anthropic") ? respond(request, 200, ANTHROPIC_MODELS) : respond(request, 200, "{\"models\": []}");
        }));

        List<String> terms = referential.entries().stream().map(entry -> entry.term().value()).toList();

        assertEquals(EcologitsModule.VOCABULARY, referential.vocabulary());
        assertEquals(
            List.of("ecologits:anthropic", "ecologits:claude-sonnet-4-5", "ecologits:claude-haiku-4-5", "ecologits:mistralai", "ecologits:openai", "ecologits:huggingface_hub", "ecologits:cohere", "ecologits:google_genai"),
            terms
        );
        assertTrue(requested.contains("https://api.ecologits.ai/v1beta/models/anthropic"), requested::toString);
    }

    @Test
    void entries_keepTheOtherProvidersWhenTheModelsOfOneCannotBeListed()
    {
        EcologitsReferential referential = new EcologitsReferential(EcologitsClientConfig.create("https://api.ecologits.ai/", null, (request, options) ->
            request.url().endsWith("/anthropic") ? respond(request, 503, "") : respond(request, 200, ANTHROPIC_MODELS)
        ));

        List<String> terms = referential.entries().stream().map(entry -> entry.term().value()).toList();

        assertEquals(List.of("ecologits:anthropic", "ecologits:mistralai", "ecologits:claude-sonnet-4-5", "ecologits:claude-haiku-4-5"), terms.subList(0, 4));
        assertTrue(terms.contains("ecologits:google_genai"));
    }

    @Test
    void entries_describeEachModelFromItsArchitectureAndWarnings()
    {
        EcologitsReferential referential = new EcologitsReferential(EcologitsClientConfig.create("https://api.ecologits.ai/", null, (request, options) ->
            request.url().endsWith("/huggingface_hub") ? respond(request, 200, HUGGINGFACE_MODELS) : respond(request, 200, "{\"models\": []}")
        ));

        Map<String, TermEntry> entries = referential.entries().stream().collect(Collectors.toMap(entry -> entry.term().key(), entry -> entry));

        assertEquals(new TermEntry(ModelProviderId.of(EcologitsModule.VOCABULARY, "huggingface_hub"), "Hugging Face Hub", Map.of()), entries.get("huggingface_hub"));
        assertEquals(
            new TermEntry(ModelId.of(EcologitsModule.VOCABULARY, "databricks/dolly-v1-6b"), null, Map.of(
                "provider", term(ModelProviderId.of(EcologitsModule.VOCABULARY, "huggingface_hub")),
                "huggingface-id", term(ModelId.of(HuggingFaceModule.VOCABULARY, "databricks/dolly-v1-6b")),
                "architecture", text("dense"), "parameters", count(6e9)
            )),
            entries.get("databricks/dolly-v1-6b")
        );
        assertEquals(Map.of("architecture", text("dense"), "parameters", counts(70e9, 405e9)), figures(entries.get("meta-llama/dense-range")));
        assertEquals(
            Map.of(
                "architecture", text("moe"),
                "parameters", count(1340e9),
                "active-parameters", counts(134e9, 400e9),
                "warnings", items(List.of(
                    text("The model architecture has not been released, expect lower precision."),
                    text("The model architecture is multimodal, expect lower precision.")
                ))
            ),
            figures(entries.get("moe-range"))
        );
        assertEquals(Map.of("architecture", text("moe"), "parameters", count(46.7e9), "active-parameters", count(12.9e9)), figures(entries.get("mistralai/Mixtral-8x7B-v0.1")));
        assertEquals(Map.of("architecture", text("dense"), "parameters", count(7e9)), figures(entries.get("dense-int")));
        assertEquals(Map.of("architecture", text("dense"), "parameters", counts(1.5e9, 3e9)), figures(entries.get("dense-float-range")));
        assertEquals(Map.of(), figures(entries.get("no-architecture")));
    }

    @Test
    void entries_nameTheProviderListingEachModel_andTheRepositoryOfHuggingFaceOnesOnly()
    {
        EcologitsReferential referential = new EcologitsReferential(EcologitsClientConfig.create("https://api.ecologits.ai/", null, (request, options) ->
            request.url().endsWith("/anthropic") ? respond(request, 200, ANTHROPIC_MODELS) : respond(request, 200, "{\"models\": []}")
        ));

        Map<String, TermEntry> entries = referential.entries().stream().collect(Collectors.toMap(entry -> entry.term().key(), entry -> entry));

        assertEquals(
            Map.of("provider", term(ModelProviderId.of(EcologitsModule.VOCABULARY, "anthropic")), "architecture", text("moe")),
            entries.get("claude-sonnet-4-5").metadata()
        );
    }

    /* What Ecologits says of a model's figures, without the provider and repository each Hugging Face model carries */
    private static Map<String, MetadataValue> figures(TermEntry entry)
    {
        Map<String, MetadataValue> figures = new LinkedHashMap<>(entry.metadata());
        figures.remove(EcologitsReferential.PROVIDER_KEY);
        figures.remove("huggingface-id");
        return figures;
    }

    private static MetadataValue count(double value)
    {
        return numeric(value, null);
    }

    private static MetadataValue counts(double min, double max)
    {
        return numericRange(min, max, null);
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
