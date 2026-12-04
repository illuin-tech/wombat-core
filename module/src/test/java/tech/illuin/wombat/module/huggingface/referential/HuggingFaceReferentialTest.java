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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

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
                "https://huggingface.co/api/models?author=mistralai&sort=downloads&direction=-1&limit=1000&expand%5B%5D=pipeline_tag",
                "https://huggingface.co/api/models?author=Qwen&sort=downloads&direction=-1&limit=1000&expand%5B%5D=pipeline_tag"
            ),
            requested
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
