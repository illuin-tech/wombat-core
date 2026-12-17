package tech.illuin.wombat.module.boavizta.connector;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaImpactResponse;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaCloudInstanceImpactRequest;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaUsage;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaServerProvider;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class BoaviztaClientConfigTest
{
    private static final String BODY = """
        {
          "impacts": {
            "gwp": {"unit": "kgCO2eq", "description": "Total climate change", "embedded": {"value": 0.25, "min": 0.1, "max": 0.4, "warnings": []}, "use": {"value": 1.5, "min": 1.0, "max": 2.0, "warnings": []}}
          },
          "node_count": 1,
          "verbose": {
            "avg_power": {"value": 12.97, "status": "COMPLETED", "unit": "W", "min": 11.7, "max": 15.6},
            "use_time_ratio": {"value": 1.0, "status": "ARCHETYPE", "unit": "/1", "min": 1.0, "max": 1.0}
          }
        }
        """;

    @Test
    void encodesTheRequestAndDecodesTheImpacts() throws IOException
    {
        AtomicReference<Request> captured = new AtomicReference<>();
        feign.Client http = (request, options) -> {
            captured.set(request);
            return Response.builder()
                .request(request)
                .status(200)
                .headers(Map.of())
                .body(BODY, StandardCharsets.UTF_8)
                .build();
        };

        /* The app's default URI, trailing slash included */
        BoaviztaClient client = BoaviztaClientConfig.create("https://api.boavizta.org/v1/", null, http);
        BoaviztaImpactResponse response = client.getInstanceImpact(
            false,
            24,
            Set.of("gwp"),
            new BoaviztaCloudInstanceImpactRequest(
                BoaviztaServerProvider.aws,
                "c5.2xlarge",
                new BoaviztaUsage("FRA", List.of(new BoaviztaUsage.LoadSegment(100, 30.0)))
            )
        );

        Request request = captured.get();
        String url = URLDecoder.decode(request.url(), StandardCharsets.UTF_8);
        assertTrue(url.startsWith("https://api.boavizta.org/v1/cloud/instance?"), url);
        assertTrue(url.contains("duration=24"), url);
        assertTrue(url.contains("criteria=gwp"), url);
        JsonNode body = JsonMapper.builderWithJackson2Defaults().build().readTree(request.body());
        assertEquals("c5.2xlarge", body.path("instance_type").asText());
        assertEquals(30.0, body.path("usage").path("time_workload").path(0).path("load_percentage").asDouble());
        /* Left out when unset, for Boavizta to apply its default */
        assertFalse(body.path("usage").has("hours_life_time"), body.toString());

        assertEquals(0.25f, response.impacts().get("gwp").embedded().value());
        assertEquals(1.5f, response.impacts().get("gwp").use().value());
        assertEquals(12.97, response.verbose().avgPower().value());
        assertEquals(1.0, response.verbose().useTimeRatio().value());
    }

    @Test
    void rejectsAProxyWithoutPort()
    {
        assertThrows(IllegalArgumentException.class, () -> BoaviztaClientConfig.create("https://api.boavizta.org/v1/", "http://proxy.example.com"));
    }

    @Test
    void ignoresABlankProxy()
    {
        assertNotNull(BoaviztaClientConfig.create("https://api.boavizta.org/v1/", " "));
    }
}
