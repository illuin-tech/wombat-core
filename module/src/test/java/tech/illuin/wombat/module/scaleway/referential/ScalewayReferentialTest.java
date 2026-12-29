package tech.illuin.wombat.module.scaleway.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.scaleway.ScalewayModule;
import tech.illuin.wombat.module.scaleway.connector.ScalewayClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.term;

class ScalewayReferentialTest
{
    private static final MetadataValue SCALEWAY = term(ServerProviderId.of(ScalewayModule.VOCABULARY, "scaleway"));

    /*
     * As the API serves it, trimmed, over the two pages 101 products take:
     * - PRO2-L, sold in two zones, one on each page;
     * - ENT1-L, retired and without hardware;
     * - L4-2-24G, with GPUs, on the second page.
     */
    private static final String PAGE_1 = """
        {"total_count": 101, "products": [
          {"sku": "/instance/server/pro2_l/fr-par-1", "product": "PRO2-L", "locality": {"zone": "fr-par-1"}, "status": "general_availability", "properties": {
            "hardware": {"cpu": {"arch": "x64", "virtual": {"count": 32}, "threads": 32}, "ram": {"description": "128 GiB", "size": 137438953472}}, "instance": {"range": "Production-Optimized", "offer_id": "PRO2-L"}
          }},
          {"sku": "/compute/ent1_l/run", "product": "ENT1-L", "status": "retired", "properties": {"instance": {"range": "ENT1", "offer_id": "ENT1-L"}}}
        ]}
        """;
    private static final String PAGE_2 = """
        {"total_count": 101, "products": [
          {"sku": "/instance/server/pro2_l/nl-ams-1", "product": "PRO2-L", "locality": {"zone": "nl-ams-1"}, "status": "general_availability", "properties": {
            "hardware": {"cpu": {"virtual": {"count": 32}}, "ram": {"size": 137438953472}}, "instance": {"offer_id": "PRO2-L"}
          }},
          {"sku": "/instance/server/l4_2_24g/fr-par-2", "product": "L4-2-24G", "status": "general_availability", "properties": {
            "hardware": {"cpu": {"virtual": {"count": 16}}, "ram": {"size": 103079215104}, "gpu": {"description": "2 x L4", "count": 2, "type": "L4"}}, "instance": {"offer_id": "L4-2-24G"}
          }}
        ]}
        """;

    @Test
    void entries_listTheProviderThenEachInstanceTypeOfEveryPageOnce_withItsSpecifications()
    {
        List<String> requested = new ArrayList<>();
        ScalewayReferential referential = new ScalewayReferential(ScalewayClientConfig.create("https://api.scaleway.com/", null, (request, options) -> {
            requested.add(request.url());
            return respond(request, 200, request.url().endsWith("&page=1") ? PAGE_1 : PAGE_2);
        }));

        List<TermEntry> entries = referential.entries();

        assertEquals(List.of(
            "https://api.scaleway.com/product-catalog/v2alpha1/public-catalog/products?product_types=instance&page_size=100&page=1",
            "https://api.scaleway.com/product-catalog/v2alpha1/public-catalog/products?product_types=instance&page_size=100&page=2"
        ), requested);
        assertEquals(List.of(
            new TermEntry(ServerProviderId.of(ScalewayModule.VOCABULARY, "scaleway"), "Scaleway", Map.of()),
            instanceType("ENT1-L", Map.of("provider-id", SCALEWAY)),
            instanceType("L4-2-24G", Map.of("provider-id", SCALEWAY, "vcpus", numeric(16, null), "memory", numeric(96, "GiB"), "gpus", numeric(2, null))),
            instanceType("PRO2-L", Map.of("provider-id", SCALEWAY, "vcpus", numeric(32, null), "memory", numeric(128, "GiB")))
        ), entries);
    }

    /* The host keeps what was listed before when nothing is, so part of the catalog would unlist the rest */
    @Test
    void entries_areEmpty_whenAPageCannotBeFetched_orTheCatalogHoldsNoInstanceType()
    {
        assertEquals(List.of(), new ScalewayReferential(ScalewayClientConfig.create("https://api.scaleway.com/", null, (request, options) ->
            request.url().endsWith("&page=1") ? respond(request, 200, PAGE_1) : respond(request, 503, "")
        )).entries());
        assertEquals(List.of(), new ScalewayReferential(ScalewayClientConfig.create("https://api.scaleway.com/", null, (request, options) ->
            respond(request, 200, "{\"products\": [], \"total_count\": 0}")
        )).entries());
    }

    private static TermEntry instanceType(String key, Map<String, MetadataValue> metadata)
    {
        return new TermEntry(CloudInstanceId.of(ScalewayModule.VOCABULARY, key), null, metadata);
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
