package tech.illuin.wombat.module.huggingface.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.huggingface.connector.HuggingFaceClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.items;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;

class HuggingFaceReferentialTest
{
    /*
     * As the Hub serves them, trimmed: a model declaring no task (as most of mistralai's), a language model, and a
     * speech model, which is left out.
     */
    private static final String MISTRALAI = """
        [
          {"_id": "1", "id": "mistralai/Mistral-7B-Instruct-v0.3", "downloads": 1654258},
          {"_id": "2", "id": "mistralai/Voxtral-Mini-4B-Realtime-2602", "downloads": 1412409, "pipeline_tag": "automatic-speech-recognition"},
          {"_id": "3", "id": "mistralai/Ministral-8B-Instruct-2410", "downloads": 52000, "pipeline_tag": "text-generation"}
        ]
        """;
    private static final String QWEN = """
        [
          {"_id": "4", "id": "Qwen/Qwen3-VL-8B-Instruct", "downloads": 2000000, "pipeline_tag": "image-text-to-text"},
          {"_id": "5", "id": "Qwen/Qwen3-Embedding-0.6B", "downloads": 1000000, "pipeline_tag": "feature-extraction"}
        ]
        """;
    /*
     * As the Hub serves them, trimmed: a dense model with no base, a mixture of experts fine-tuned from its base, an AWQ
     * and a GGUF quantization, and a merge of two models with neither weights nor config the Hub could read.
     */
    private static final String DESCRIBED = """
        [
          {"id": "Qwen/Qwen3-32B", "pipeline_tag": "text-generation", "safetensors": {"parameters": {"BF16": 32762123264}, "total": 32762123264},
           "config": {"architectures": ["Qwen3ForCausalLM"], "model_type": "qwen3", "tokenizer_config": {"eos_token": "<|im_end|>"}}},
          {"id": "Qwen/Qwen3-30B-A3B", "pipeline_tag": "text-generation", "safetensors": {"parameters": {"BF16": 30532122624}, "total": 30532122624},
           "config": {"architectures": ["Qwen3MoeForCausalLM"], "model_type": "qwen3_moe", "num_experts": 128, "num_experts_per_tok": 8},
           "baseModels": {"relation": "finetune", "models": [{"_id": "a", "id": "Qwen/Qwen3-30B-A3B-Base"}]}},
          {"id": "Qwen/Qwen3-14B-AWQ", "pipeline_tag": "text-generation", "safetensors": {"parameters": {"I32": 13212057600, "BF16": 1556249600}, "total": 14768307200},
           "config": {"model_type": "qwen3", "quantization_config": {"bits": 4, "quant_method": "awq_marlin"}},
           "baseModels": {"relation": "quantized", "models": [{"_id": "b", "id": "Qwen/Qwen3-14B"}]}},
          {"id": "Qwen/Qwen2.5-1.5B-Instruct-GGUF", "pipeline_tag": "text-generation", "gguf": {"total": 1777088000, "architecture": "qwen2", "context_length": 8192},
           "baseModels": {"relation": "quantized", "models": [{"_id": "c", "id": "Qwen/Qwen2.5-1.5B-Instruct"}]}},
          {"id": "Qwen/Qwen3-8B-Merged", "baseModels": {"relation": "merge", "models": [{"_id": "d", "id": "Qwen/Qwen3-8B"}, {"_id": "e", "id": "Qwen/Qwen3-8B-Base"}]}}
        ]
        """;
    private static final String EXPAND = "&expand%5B%5D=pipeline_tag&expand%5B%5D=safetensors&expand%5B%5D=gguf&expand%5B%5D=config&expand%5B%5D=baseModels";

    @Test
    void terms_listTheLanguageModelsOfEachAuthor_inTheAuthorsOrder()
    {
        List<String> requested = new ArrayList<>();
        HuggingFaceReferential referential = new HuggingFaceReferential(HuggingFaceClientConfig.create("https://huggingface.co/", null, (request, options) -> {
            requested.add(request.url());
            return request.url().contains("author=Qwen")
                ? respond(request, 200, QWEN)
                : respond(request, 200, MISTRALAI);
        }), List.of("mistralai", "Qwen"));

        List<Term> terms = referential.entries().stream().map(TermEntry::term).toList();

        assertEquals(HuggingFaceModule.VOCABULARY, referential.vocabulary());
        assertEquals(
            List.of("hf:mistralai/Ministral-8B-Instruct-2410", "hf:mistralai/Mistral-7B-Instruct-v0.3", "hf:Qwen/Qwen3-VL-8B-Instruct"),
            terms.stream().map(Term::value).toList()
        );
        assertInstanceOf(ModelId.class, terms.get(0));
        assertEquals(
            List.of(
                "https://huggingface.co/api/models?author=mistralai&sort=downloads&direction=-1&limit=1000" + EXPAND,
                "https://huggingface.co/api/models?author=Qwen&sort=downloads&direction=-1&limit=1000" + EXPAND
            ),
            requested
        );
    }

    @Test
    void entries_describeEachModelFromItsWeightsConfigAndBaseModels()
    {
        HuggingFaceReferential referential = new HuggingFaceReferential(HuggingFaceClientConfig.create("https://huggingface.co/", null, (request, options) ->
            respond(request, 200, DESCRIBED)
        ), List.of("Qwen"));

        Map<String, TermEntry> entries = referential.entries().stream().collect(Collectors.toMap(entry -> entry.term().key(), entry -> entry));

        assertEquals(new TermEntry(ModelId.of(HuggingFaceModule.VOCABULARY, "Qwen/Qwen3-32B"), null, Map.of("open-weights", flag(true), "parameters", numeric(32762123264L, null))), entries.get("Qwen/Qwen3-32B"));
        assertEquals(
            List.of("open-weights", "parameters", "architecture", "base-model", "base-model-relation"),
            List.copyOf(entries.get("Qwen/Qwen3-30B-A3B").metadata().keySet())
        );
        assertEquals(
            Map.of("open-weights", flag(true), "parameters", numeric(30532122624L, null), "architecture", text("moe"), "base-model", term(ModelId.of("hf:Qwen/Qwen3-30B-A3B-Base")), "base-model-relation", text("finetune")),
            entries.get("Qwen/Qwen3-30B-A3B").metadata()
        );
        assertEquals(
            Map.of("open-weights", flag(true), "parameters", numeric(14768307200L, null), "quantization", text("awq"), "base-model", term(ModelId.of("hf:Qwen/Qwen3-14B")), "base-model-relation", text("quantized")),
            entries.get("Qwen/Qwen3-14B-AWQ").metadata()
        );
        assertEquals(
            Map.of("open-weights", flag(true), "parameters", numeric(1777088000L, null), "quantization", text("gguf"), "base-model", term(ModelId.of("hf:Qwen/Qwen2.5-1.5B-Instruct")), "base-model-relation", text("quantized")),
            entries.get("Qwen/Qwen2.5-1.5B-Instruct-GGUF").metadata()
        );
        assertEquals(
            Map.of("open-weights", flag(true), "base-model", items(List.of(term(ModelId.of("hf:Qwen/Qwen3-8B")), term(ModelId.of("hf:Qwen/Qwen3-8B-Base")))), "base-model-relation", text("merge")),
            entries.get("Qwen/Qwen3-8B-Merged").metadata()
        );
    }

    @Test
    void terms_leaveOutAnAuthorWhoseModelsCannotBeListed()
    {
        HuggingFaceReferential referential = new HuggingFaceReferential(HuggingFaceClientConfig.create("https://huggingface.co/", null, (request, options) ->
            request.url().contains("author=Qwen")
                ? respond(request, 429, "")
                : respond(request, 200, MISTRALAI)
        ), List.of("Qwen", "mistralai"));

        assertEquals(
            List.of("hf:mistralai/Ministral-8B-Instruct-2410", "hf:mistralai/Mistral-7B-Instruct-v0.3"),
            referential.entries().stream().map(TermEntry::term).toList().stream().map(Term::value).toList()
        );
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
