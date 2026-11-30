package tech.illuin.wombat.module.scaphandre.profile;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory;
import tech.illuin.wombat.module.kubernetes_api.profile.InventoryUnavailableException;
import tech.illuin.wombat.module.kubernetes_api.profile.ResourceAmount;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScaphandreClusterInventoryTest
{
    private static final double GIB = 1024.0 * 1024 * 1024;

    @Test
    void nodes_areToldWithTheirCapacityOnly() throws InventoryUnavailableException
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(anyString())).thenReturn(vector(
            series(96, "node", "n2", "resource", "cpu"),
            series(256 * GIB, "node", "n2", "resource", "memory"),
            series(96, "node", "n1", "resource", "cpu"),
            series(256 * GIB, "node", "n1", "resource", "memory")
        ));

        List<ClusterInventory.Node> nodes = new ScaphandreClusterInventory(client, "cluster=\"paris\"").nodes();

        assertEquals(List.of(
            new ClusterInventory.Node("n1", null, Map.of(), new ResourceAmount(96, 256 * GIB)),
            new ClusterInventory.Node("n2", null, Map.of(), new ResourceAmount(96, 256 * GIB))
        ), nodes);
        verify(client).query("max by (node, resource) (kube_node_status_capacity{resource=~\"cpu|memory\", cluster=\"paris\"})");
    }

    @Test
    void nodes_areUnavailableWithoutKubeStateMetrics()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(anyString())).thenReturn(vector());
        ScaphandreClusterInventory inventory = new ScaphandreClusterInventory(client, null);

        InventoryUnavailableException e = assertThrows(InventoryUnavailableException.class, inventory::nodes);
        assertTrue(e.getMessage().contains("kube-state-metrics"), e.getMessage());
    }

    @Test
    void nodes_areUnavailableWhenPrometheusIsUnreachable()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        Request request = Request.create(Request.HttpMethod.GET, "/", Map.of(), null, StandardCharsets.UTF_8, null);
        when(client.query(anyString())).thenThrow(new FeignException.ServiceUnavailable("down", request, null, Map.of()));

        assertThrows(InventoryUnavailableException.class, new ScaphandreClusterInventory(client, null)::nodes);
    }

    @Test
    void quotasAndPods_areNotRead()
    {
        ScaphandreClusterInventory inventory = new ScaphandreClusterInventory(mock(PrometheusClient.class), null);

        assertThrows(InventoryUnavailableException.class, () -> inventory.quotas("shop"));
        assertThrows(InventoryUnavailableException.class, () -> inventory.pods(Set.of()));
        assertTrue(inventory.apiServerHost().isEmpty());
    }

    static PrometheusQueryResponse vector(PrometheusQueryResponse.Result... results)
    {
        return new PrometheusQueryResponse("success", new PrometheusQueryResponse.Data("vector", Arrays.asList(results)));
    }

    static PrometheusQueryResponse.Result series(double value, String... labels)
    {
        ObjectNode metric = JsonNodeFactory.instance.objectNode();
        for (int i = 0; i < labels.length; i += 2)
            metric.put(labels[i], labels[i + 1]);
        return new PrometheusQueryResponse.Result(metric, List.of(new TextNode("1764331200"), new TextNode(Double.toString(value))));
    }
}
