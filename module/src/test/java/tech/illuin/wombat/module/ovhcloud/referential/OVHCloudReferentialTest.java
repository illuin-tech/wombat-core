package tech.illuin.wombat.module.ovhcloud.referential;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.ovhcloud.OVHCloudModule;
import tech.illuin.wombat.module.ovhcloud.connector.OVHCloudClientConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.term;

class OVHCloudReferentialTest
{
    private static final MetadataValue OVHCLOUD = term(ServerProviderId.of(OVHCloudModule.VOCABULARY, "ovhcloud"));

    /*
     * As the API serves it, trimmed:
     * - t2-le-45, with a GPU;
     * - b3-16, sold by the hour and by the hour in three availability zones;
     * - win-b2-60, a Windows instance type;
     * - eg-7, whose memory is made missing here;
     * - metal.eg-32, which the catalog does not specify, and an option of b2-15, which is no instance type.
     */
    private static final String CATALOG = """
        {
          "catalogId": 4211, "locale": {"currencyCode": "EUR", "subsidiary": "FR"}, "plans": [],
          "addons": [
            {"planCode": "t2-le-45.consumption", "invoiceName": "t2-le-45", "product": "publiccloud-instance", "blobs": {"technical": {
              "cpu": {"cores": 15, "type": "vCore"}, "gpu": {"memory": {"interface": "HBM2", "size": 32}, "model": "Tesla V100S", "number": 1}, "memory": {"size": 45}, "name": "t2-le-45", "os": {"family": "linux"}
            }}},
            {"planCode": "b3-16.consumption", "invoiceName": "b3-16", "product": "publiccloud-instance", "blobs": {"commercial": {"name": "b3-16"}, "technical": {
              "cpu": {"cores": 4, "frequency": 2.3}, "memory": {"size": 16}, "name": "b3-16", "os": {"family": "linux"}
            }}},
            {"planCode": "b3-16.consumption.3AZ", "invoiceName": "b3-16", "product": "publiccloud-instance", "blobs": {"technical": {
              "cpu": {"cores": 4, "frequency": 2.3}, "memory": {"size": 16}, "name": "b3-16", "os": {"family": "linux"}
            }}},
            {"planCode": "win-b2-60.consumption", "invoiceName": "win-b2-60", "product": "publiccloud-instance", "blobs": {"technical": {
              "cpu": {"cores": 16}, "memory": {"size": 60}, "name": "win-b2-60", "os": {"family": "windows"}
            }}},
            {"planCode": "eg-7.consumption", "invoiceName": "eg-7", "product": "publiccloud-instance", "blobs": {"technical": {"cpu": {"cores": 2}, "name": "eg-7", "os": {"family": "linux"}}}},
            {"planCode": "metal.eg-32.monthly.postpaid", "invoiceName": "metal.eg-32", "product": "publiccloud-instance", "blobs": null},
            {"planCode": "b2-15.option.dc-adp.consumption", "invoiceName": "b2-15.dc-adp", "product": "publiccloud-instance-option-dc-adp", "blobs": {}}
          ]
        }
        """;

    @Test
    void entries_listTheProviderThenEachLinuxInstanceTypeOnce_withItsSpecifications()
    {
        List<String> requested = new ArrayList<>();
        OVHCloudReferential referential = new OVHCloudReferential(OVHCloudClientConfig.create("https://api.ovh.com/1.0/", null, (request, options) -> {
            requested.add(request.url());
            return respond(request, 200, CATALOG);
        }));

        List<TermEntry> entries = referential.entries();

        assertEquals(List.of("https://api.ovh.com/1.0/order/catalog/public/cloud?ovhSubsidiary=FR"), requested);
        assertEquals(List.of(
            new TermEntry(ServerProviderId.of(OVHCloudModule.VOCABULARY, "ovhcloud"), "OVHcloud", Map.of()),
            instanceType("b3-16", Map.of("provider-id", OVHCLOUD, "vcpus", numeric(4, null), "memory", numeric(16, "GB"))),
            instanceType("eg-7", Map.of("provider-id", OVHCLOUD, "vcpus", numeric(2, null))),
            instanceType("t2-le-45", Map.of("provider-id", OVHCLOUD, "vcpus", numeric(15, null), "memory", numeric(45, "GB"), "gpus", numeric(1, null)))
        ), entries);
    }

    /* The host keeps what was listed before when nothing is, so the provider alone would unlist every instance type */
    @Test
    void entries_areEmpty_whenTheCatalogCannotBeFetched_orHoldsNoInstanceType()
    {
        assertEquals(List.of(), new OVHCloudReferential(OVHCloudClientConfig.create("https://api.ovh.com/1.0/", null, (request, options) -> respond(request, 503, ""))).entries());
        assertEquals(List.of(), new OVHCloudReferential(OVHCloudClientConfig.create("https://api.ovh.com/1.0/", null, (request, options) -> respond(request, 200, "{\"addons\": []}"))).entries());
    }

    private static TermEntry instanceType(String key, Map<String, MetadataValue> metadata)
    {
        return new TermEntry(CloudInstanceId.of(OVHCloudModule.VOCABULARY, key), null, metadata);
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
