package tech.illuin.wombat.module.openmodels.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.module.openmodels.OpenModelsModule;
import tech.illuin.wombat.module.openmodels.connector.OpenModelsClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class OpenModelsReferentialTest
{
    /* As the API serves them, trimmed: every field but the id is ignored */
    private static final String PROVIDERS = """
        {"items": [{"id": "anthropic", "name": "Anthropic"}, {"id": "together-ai", "name": "Together AI"}],
         "pagination": {"total": 2, "page": 1, "limit": 100, "total_pages": 1}}
        """;
    private static final String MODELS_PAGE_1 = """
        {"items": [{"id": "claude-sonnet-4-5", "parameter_count": null}, {"id": "deepseek-v3", "parameter_count": "671000000000"}],
         "pagination": {"total": 3, "page": 1, "limit": 2, "total_pages": 2}}
        """;
    private static final String MODELS_PAGE_2 = """
        {"items": [{"id": "gpt-5-4-mini"}],
         "pagination": {"total": 3, "page": 2, "limit": 2, "total_pages": 2}}
        """;

    @Test
    void terms_listEveryProviderThenEveryModel_acrossPages()
    {
        List<String> requested = new ArrayList<>();
        OpenModelsReferential referential = referential((request, options) -> {
            requested.add(request.url());
            if (request.url().contains("/api/providers"))
                return respond(request, 200, PROVIDERS);
            return respond(request, 200, request.url().contains("page=1") ? MODELS_PAGE_1 : MODELS_PAGE_2);
        });

        List<Term> terms = referential.terms();

        assertEquals(OpenModelsModule.VOCABULARY, referential.vocabulary());
        assertEquals(
            List.of("openmodels:anthropic", "openmodels:together-ai", "openmodels:claude-sonnet-4-5", "openmodels:deepseek-v3", "openmodels:gpt-5-4-mini"),
            terms.stream().map(Term::value).toList()
        );
        assertInstanceOf(ModelProviderId.class, terms.getFirst());
        assertInstanceOf(ModelId.class, terms.getLast());
        assertEquals(
            List.of(
                "https://api.openmodels.run/api/providers?page=1&limit=100",
                "https://api.openmodels.run/api/models?page=1&limit=100",
                "https://api.openmodels.run/api/models?page=2&limit=100"
            ),
            requested
        );
    }

    @Test
    void terms_keepThePagesReadBeforeAListingFails()
    {
        OpenModelsReferential referential = referential((request, options) -> {
            if (request.url().contains("/api/providers"))
                return respond(request, 503, "");
            return request.url().contains("page=1") ? respond(request, 200, MODELS_PAGE_1) : respond(request, 429, "");
        });

        List<String> terms = referential.terms().stream().map(Term::value).toList();

        assertEquals(List.of("openmodels:claude-sonnet-4-5", "openmodels:deepseek-v3"), terms);
    }

    private static OpenModelsReferential referential(feign.Client client)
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
