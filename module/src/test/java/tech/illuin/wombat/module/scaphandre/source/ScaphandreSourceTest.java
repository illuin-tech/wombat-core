package tech.illuin.wombat.module.scaphandre.source;

import tech.illuin.wombat.core.asset.Asset;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.source.WombatSourceException;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.module.scaphandre.ScaphandreSettings;
import tech.illuin.wombat.module.scaphandre.ScaphandreBareServerProfile;
import tech.illuin.wombat.module.scaphandre.ScaphandreModule;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.PowerState.ACTIVE_ONLY;
import static tech.illuin.wombat.core.activity.commons.PowerState.IDLE_ONLY;
import static tech.illuin.wombat.module.scaphandre.ScaphandreSettings.PowerMode.REPORTED;
import static tech.illuin.wombat.module.scaphandre.ScaphandreSettings.PowerMode.WITH_HOST_SHARE;

class ScaphandreSourceTest
{
    private static final Instant HEARTBEAT = Instant.parse("2026-11-28T12:00:00Z");

    @Test
    void source_namesTheContainersAfterKubeStateMetricsAndSamplesTheirCpuAndPower() throws WombatSourceException
    {
        Map<String, KubernetesData> data = byContainer(sample(new ScaphandreSource(cluster()), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED)));

        KubernetesData worker = data.get("worker");
        assertEquals("shop", worker.namespace());
        assertEquals("busy-1", worker.pod());
        assertEquals("cluster", worker.cluster());
        // 6.25 % of the node's 8 logical CPUs
        assertEquals(0.5e9, worker.cpuNanocores(), 1);
        assertEquals(PowerDraw.of(new PowerDraw.Part(Set.of(PowerComponent.CPU, PowerComponent.MEMORY), ACTIVE_ONLY, 3.0)), worker.power());
    }

    @Test
    void source_coversThePlatformOnHostsReadingPsys() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("scaph_host_energy_microjoules"))).thenReturn(vector(
            series(1, "instance", "n1", "value_source", "powercap_rapl_psys"),
            series(1, "instance", "n1", "domain_name", "dram")
        ));

        KubernetesData worker = byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED))).get("worker");

        assertEquals(Set.of(PowerComponent.PLATFORM), worker.power().parts().getFirst().covers());
    }

    @Test
    void source_coversTheCpuAloneOnHostsWithoutDram() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("scaph_host_energy_microjoules"))).thenReturn(vector(series(1, "instance", "n1")));

        KubernetesData worker = byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED))).get("worker");

        assertEquals(Set.of(PowerComponent.CPU), worker.power().parts().getFirst().covers());
    }

    /* The host's 48 W minus its containers' 4 W, shared by CPU: worker has 0.5 of the containers' 0.625 cores */
    @Test
    void source_addsAShareOfTheUnattributedPowerWithHostShare() throws WombatSourceException
    {
        PrometheusClient client = cluster();

        Map<String, KubernetesData> data = byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), WITH_HOST_SHARE)));

        Set<PowerComponent> covers = Set.of(PowerComponent.CPU, PowerComponent.MEMORY);
        assertEquals(PowerDraw.of(new PowerDraw.Part(covers, ACTIVE_ONLY, 3.0), new PowerDraw.Part(covers, IDLE_ONLY, 44.0 * 0.5 / 0.625)), data.get("worker").power());
        assertEquals(1.0 + 44.0 * 0.125 / 0.625, data.get("coredns").power().totalWatts(), 1e-9);
    }

    @Test
    void source_recordsThePowerAsScaphandreReportsItByDefault() throws WombatSourceException
    {
        PrometheusClient client = cluster();

        byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED)));

        verify(client, never()).query(contains("avg_over_time(scaph_host_power_microwatts"));
    }

    @Test
    void source_leavesOutTheContainersKubeStateMetricsDoesNotKnow() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("kube_pod_container_info"))).thenReturn(vector(
            series(1, "namespace", "shop", "pod", "busy-1", "container", "worker", "container_id", "containerd://aaa")
        ));

        Map<String, KubernetesData> data = byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED)));

        assertEquals(Set.of("worker"), data.keySet());
    }

    @Test
    void source_keepsTheWhitelistedNamespaces() throws WombatSourceException
    {
        Map<String, KubernetesData> data = byContainer(sample(new ScaphandreSource(cluster()), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of("kube-system"), REPORTED)));

        assertEquals(Set.of("coredns"), data.keySet());
    }

    /* A restarted container has a new ID under the same name: both count */
    @Test
    void source_addsUpTheIdsOfARestartedContainer() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("kube_pod_container_info"))).thenReturn(vector(
            series(1, "namespace", "shop", "pod", "busy-1", "container", "worker", "container_id", "containerd://aaa"),
            series(1, "namespace", "shop", "pod", "busy-1", "container", "worker", "container_id", "containerd://ccc")
        ));
        when(client.query(contains("scaph_process_power_consumption_microwatts"))).thenReturn(vector(
            series(3e6, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "aaa"),
            series(2e6, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "ccc")
        ));

        KubernetesData worker = byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED))).get("worker");

        assertEquals(5.0, worker.power().totalWatts(), 1e-9);
    }

    /* A StatefulSet pod moved within the window from a node reading dram to one without: each reading keeps its coverage */
    @Test
    void source_keepsTheReadingsOfAContainerSeenOnTwoNodes() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("kube_pod_container_info"))).thenReturn(vector(
            series(1, "namespace", "shop", "pod", "db-0", "container", "db", "container_id", "containerd://aaa"),
            series(1, "namespace", "shop", "pod", "db-0", "container", "db", "container_id", "containerd://ccc")
        ));
        when(client.query(contains("kube_node_status_capacity"))).thenReturn(vector(series(8, "node", "n1"), series(8, "node", "n2")));
        when(client.query(contains("scaph_process_cpu_usage_percentage"))).thenReturn(vector(
            series(6.25, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "aaa"),
            series(6.25, "instance", "n2", "kubernetes_node_name", "n2", "container_id", "ccc")
        ));
        when(client.query(contains("scaph_process_power_consumption_microwatts"))).thenReturn(vector(
            series(3e6, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "aaa"),
            series(2e6, "instance", "n2", "kubernetes_node_name", "n2", "container_id", "ccc")
        ));
        when(client.query(contains("scaph_host_energy_microjoules"))).thenReturn(vector(
            series(1, "instance", "n1"),
            series(1, "instance", "n1", "domain_name", "dram"),
            series(1, "instance", "n2")
        ));

        KubernetesData db = byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED))).get("db");

        assertEquals(1e9, db.cpuNanocores(), 1);
        assertEquals(Set.copyOf(List.of(
            new PowerDraw.Part(Set.of(PowerComponent.CPU, PowerComponent.MEMORY), ACTIVE_ONLY, 3.0),
            PowerDraw.Part.of(PowerComponent.CPU, ACTIVE_ONLY, 2.0)
        )), Set.copyOf(db.power().parts()));
    }

    /* Their CPU is unknown, so recorded as none, the power as Scaphandre reports it */
    @Test
    void source_recordsNoCpuForTheContainersOfNodesWithoutCapacity() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("kube_node_status_capacity"))).thenReturn(vector());

        KubernetesData worker = byContainer(sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED))).get("worker");

        assertEquals(0.0, worker.cpuNanocores());
        assertEquals(3.0, worker.power().totalWatts(), 1e-9);
    }

    @Test
    void source_queriesOverTheTimeSinceTheLastPollWithTheSelector() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        Asset asset = Asset.of(AssetIdentity.of("cluster", "prod", ScaphandreModule.TYPE), ScaphandreModule.TYPE, profile(), new ScaphandreSettings("http://prometheus", null, null, null, null, "cluster=\"paris\"", WITH_HOST_SHARE, Period.ZERO));

        sample(new ScaphandreSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset);

        ArgumentCaptor<String> queries = ArgumentCaptor.forClass(String.class);
        verify(client, atLeastOnce()).query(queries.capture());
        assertEquals(6, queries.getAllValues().size());
        for (String query : queries.getAllValues())
            assertTrue(query.contains("cluster=\"paris\""), query);
        assertTrue(queries.getAllValues().stream().filter(query -> query.contains("scaph_process_")).allMatch(query -> query.contains("[300s]")));
    }

    @Test
    void source_wrapsAnUnreachablePrometheus()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        Request request = Request.create(Request.HttpMethod.GET, "/", Map.of(), null, StandardCharsets.UTF_8, null);
        when(client.query(anyString())).thenThrow(new FeignException.ServiceUnavailable("down", request, null, Map.of()));
        ScaphandreSource source = new ScaphandreSource(client);
        Asset asset = asset(Set.of(), REPORTED);

        assertThrows(WombatSourceException.class, () -> sample(source, HEARTBEAT, HEARTBEAT.minusSeconds(300), asset));
    }

    private static Map<String, KubernetesData> byContainer(List<MetricData> data)
    {
        return data.stream()
            .map(KubernetesData.class::cast)
            .collect(Collectors.toMap(KubernetesData::serviceId, sample -> sample));
    }

    /*
     * One node of 8 logical CPUs and 48 W, reading its packages and dram, running a "shop" worker (6.25 % of the CPU,
     * 3 W) and a kube-system coredns (1.5625 %, 1 W).
     */
    private static PrometheusClient cluster()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(contains("kube_pod_container_info"))).thenReturn(vector(
            series(1, "namespace", "shop", "pod", "busy-1", "container", "worker", "container_id", "containerd://aaa"),
            series(1, "namespace", "kube-system", "pod", "coredns-1", "container", "coredns", "container_id", "containerd://bbb")
        ));
        when(client.query(contains("kube_node_status_capacity"))).thenReturn(vector(series(8, "node", "n1")));
        when(client.query(contains("scaph_process_cpu_usage_percentage"))).thenReturn(vector(
            series(6.25, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "aaa"),
            series(1.5625, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "bbb")
        ));
        when(client.query(contains("scaph_process_power_consumption_microwatts"))).thenReturn(vector(
            series(3e6, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "aaa"),
            series(1e6, "instance", "n1", "kubernetes_node_name", "n1", "container_id", "bbb")
        ));
        when(client.query(contains("scaph_host_energy_microjoules"))).thenReturn(vector(
            series(1, "instance", "n1"),
            series(1, "instance", "n1", "domain_name", "dram")
        ));
        when(client.query(contains("avg_over_time(scaph_host_power_microwatts"))).thenReturn(vector(series(48e6, "instance", "n1")));
        return client;
    }

    private static PrometheusQueryResponse vector(PrometheusQueryResponse.Result... results)
    {
        return new PrometheusQueryResponse("success", new PrometheusQueryResponse.Data("vector", Arrays.asList(results)));
    }

    private static PrometheusQueryResponse.Result series(double value, String... labels)
    {
        ObjectNode metric = JsonNodeFactory.instance.objectNode();
        for (int i = 0; i < labels.length; i += 2)
            metric.put(labels[i], labels[i + 1]);
        return new PrometheusQueryResponse.Result(metric, List.of(new TextNode("1764331200"), new TextNode(Double.toString(value))));
    }

    private static Asset asset(Set<String> namespaces, ScaphandreSettings.PowerMode powerMode)
    {
        return Asset.of(AssetIdentity.of("cluster", "prod", ScaphandreModule.TYPE), ScaphandreModule.TYPE, profile(), new ScaphandreSettings("http://prometheus", null, null, null, namespaces, null, powerMode, Period.ZERO));
    }

    private static ScaphandreBareServerProfile profile()
    {
        return new ScaphandreBareServerProfile(Country.FRANCE, Lifetime.ofYears(5), new BareServerProfile.CPU(2, 24, 2, null), new BareServerProfile.RAM(8, 32), null, null, null, 1);
    }

    private static List<MetricData> sample(ScaphandreSource source, Instant heartbeat, Instant lastActivation, Asset asset) throws WombatSourceException
    {
        return source.source(asset.identity(), asset.profile(), asset.settings(), heartbeat, lastActivation);
    }
}
