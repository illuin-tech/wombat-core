package tech.illuin.wombat.module.boavizta.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoaviztaReferentialTest
{
    @Test
    void terms_listEachProviderFollowedByItsInstanceTypes()
    {
        List<String> requested = new ArrayList<>();
        BoaviztaReferential referential = new BoaviztaReferential(BoaviztaClientConfig.create("https://api.boavizta.org/v1/", null, (request, options) -> {
            requested.add(request.url());
            return request.url().endsWith("provider=aws") ? respond(request, 200, "[\"m5.large\", \"c5a.4xlarge\"]") : respond(request, 200, "[]");
        }));

        List<String> terms = referential.terms().stream().map(Term::value).toList();

        assertEquals(BoaviztaModule.VOCABULARY, referential.vocabulary());
        assertEquals(List.of("boavizta:aws", "boavizta:m5.large", "boavizta:c5a.4xlarge", "boavizta:azure", "boavizta:gcp", "boavizta:ovhcloud", "boavizta:scaleway"), terms);
        assertTrue(requested.contains("https://api.boavizta.org/v1/cloud/instance/all_instances?provider=aws"), requested::toString);
    }

    @Test
    void terms_keepTheOtherProvidersWhenTheInstanceTypesOfOneCannotBeListed()
    {
        BoaviztaReferential referential = new BoaviztaReferential(BoaviztaClientConfig.create("https://api.boavizta.org/v1/", null, (request, options) ->
            request.url().endsWith("provider=aws") ? respond(request, 503, "") : respond(request, 200, "[\"dev1-s\"]")
        ));

        List<String> terms = referential.terms().stream().map(Term::value).toList();

        assertEquals(List.of("boavizta:aws", "boavizta:azure", "boavizta:dev1-s", "boavizta:gcp", "boavizta:ovhcloud", "boavizta:scaleway"), terms);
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
