package tech.illuin.wombat.module.ecologits.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EcologitsReferentialTest
{
    /* As the API serves it, architecture and warnings included */
    private static final String ANTHROPIC_MODELS = """
        {"models": [
          {"provider": "anthropic", "name": "claude-sonnet-4-5", "architecture": {"type": "moe"}, "warnings": []},
          {"provider": "anthropic", "name": "claude-haiku-4-5", "architecture": {"type": "moe"}, "warnings": []}
        ]}
        """;

    @Test
    void terms_listEachProviderFollowedByItsModels()
    {
        List<String> requested = new ArrayList<>();
        EcologitsReferential referential = new EcologitsReferential(EcologitsClientConfig.create("https://api.ecologits.ai/", null, (request, options) -> {
            requested.add(request.url());
            return request.url().endsWith("/anthropic") ? respond(request, 200, ANTHROPIC_MODELS) : respond(request, 200, "{\"models\": []}");
        }));

        List<String> terms = referential.terms().stream().map(Term::value).toList();

        assertEquals(EcologitsModule.VOCABULARY, referential.vocabulary());
        assertEquals(
            List.of("ecologits:anthropic", "ecologits:claude-sonnet-4-5", "ecologits:claude-haiku-4-5", "ecologits:mistralai", "ecologits:openai", "ecologits:huggingface_hub", "ecologits:cohere", "ecologits:google_genai"),
            terms
        );
        assertTrue(requested.contains("https://api.ecologits.ai/v1beta/models/anthropic"), requested::toString);
    }

    @Test
    void terms_keepTheOtherProvidersWhenTheModelsOfOneCannotBeListed()
    {
        EcologitsReferential referential = new EcologitsReferential(EcologitsClientConfig.create("https://api.ecologits.ai/", null, (request, options) ->
            request.url().endsWith("/anthropic") ? respond(request, 503, "") : respond(request, 200, ANTHROPIC_MODELS)
        ));

        List<String> terms = referential.terms().stream().map(Term::value).toList();

        assertEquals(List.of("ecologits:anthropic", "ecologits:mistralai", "ecologits:claude-sonnet-4-5", "ecologits:claude-haiku-4-5"), terms.subList(0, 4));
        assertTrue(terms.contains("ecologits:google_genai"));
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
