package tech.illuin.wombat.module.kepler.source;

import tech.illuin.wombat.core.asset.Asset;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.source.WombatSourceException;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.module.kepler.KeplerSettings;
import tech.illuin.wombat.module.kepler.KeplerModule;
import tech.illuin.wombat.module.kepler.KeplerBareServerProfile;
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
import static tech.illuin.wombat.core.activity.commons.PowerComponent.CPU;
import static tech.illuin.wombat.core.activity.commons.PowerComponent.GPU;
import static tech.illuin.wombat.core.activity.commons.PowerComponent.MEMORY;
import static tech.illuin.wombat.core.activity.commons.PowerComponent.PLATFORM;
import static tech.illuin.wombat.core.activity.commons.PowerState.ACTIVE_ONLY;
import static tech.illuin.wombat.core.activity.commons.PowerState.IDLE_ONLY;
import static tech.illuin.wombat.module.kepler.KeplerSettings.PowerMode.REPORTED;
import static tech.illuin.wombat.module.kepler.KeplerSettings.PowerMode.WITH_IDLE_SHARE;

class KeplerSourceTest
{
    private static final Instant HEARTBEAT = Instant.parse("2026-11-28T12:00:00Z");

    @Test
    void source_joinsContainersToTheirPodsAndAddsTheirShareOfIdlePower() throws WombatSourceException
    {
        PrometheusClient client = cluster();

        Map<String, KubernetesData> data = byContainer(sample(new KeplerSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), WITH_IDLE_SHARE)));

        KubernetesData worker = data.get("worker");
        assertEquals("shop", worker.namespace());
        assertEquals("busy-1", worker.pod());
        assertEquals("cluster", worker.cluster());
        assertEquals(0.6e9, worker.cpuNanocores(), 1);
        // 6 W active, plus 0.6 of the node's 1.0 core of 20 W idle
        assertEquals(PowerDraw.of(PowerDraw.Part.of(CPU, ACTIVE_ONLY, 6.0), PowerDraw.Part.of(CPU, IDLE_ONLY, 12.0)), worker.power());
        assertEquals(1.0 + 4.0, data.get("sidecar").power().totalWatts(), 1e-9);
        assertEquals(0.5 + 4.0, data.get("coredns").power().totalWatts(), 1e-9);
    }

    @Test
    void source_recordsThePowerAsKeplerReportsIt() throws WombatSourceException
    {
        PrometheusClient client = cluster();

        Map<String, KubernetesData> data = byContainer(sample(new KeplerSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED)));

        assertEquals(PowerDraw.of(PowerDraw.Part.of(CPU, ACTIVE_ONLY, 6.0)), data.get("worker").power());
        verify(client, never()).query(contains("kepler_node_cpu_idle_joules_total"));
    }

    @Test
    void source_tellsTheMeasuredComponentsApart() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("kepler_container_cpu_joules_total"))).thenReturn(vector(
            series(5.0, "node_name", "n1", "pod_id", "p1", "container_name", "worker", "zone", "core"),
            series(1.0, "node_name", "n1", "pod_id", "p1", "container_name", "worker", "zone", "uncore"),
            series(2.0, "node_name", "n1", "pod_id", "p1", "container_name", "worker", "zone", "dram")
        ));
        when(client.query(contains("kepler_container_gpu_joules_total"))).thenReturn(vector(
            series(150.0, "node_name", "n1", "pod_id", "p1", "container_name", "worker")
        ));

        KubernetesData worker = byContainer(sample(new KeplerSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED))).get("worker");

        // core and uncore both belong to the CPU package
        assertEquals(PowerDraw.of(
            PowerDraw.Part.of(CPU, ACTIVE_ONLY, 6.0),
            PowerDraw.Part.of(MEMORY, ACTIVE_ONLY, 2.0),
            PowerDraw.Part.of(GPU, ACTIVE_ONLY, 150.0)
        ), worker.power());
    }

    /* The platform's power holds the GPUs': reading them too would count their watts twice */
    @Test
    void source_readsNoGpuPowerWithPsys() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("kepler_container_cpu_joules_total"))).thenReturn(vector(
            series(9.0, "node_name", "n1", "pod_id", "p1", "container_name", "worker", "zone", "psys")
        ));
        when(client.query(contains("kepler_container_gpu_joules_total"))).thenReturn(vector(
            series(150.0, "node_name", "n1", "pod_id", "p1", "container_name", "worker", "gpu", "0")
        ));

        KubernetesData worker = byContainer(sample(new KeplerSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), REPORTED, Set.of("psys"), null, Period.ZERO))).get("worker");

        assertEquals(PowerDraw.of(PowerDraw.Part.of(PLATFORM, ACTIVE_ONLY, 9.0)), worker.power());
        verify(client, never()).query(contains("kepler_container_gpu_joules_total"));
    }

    @Test
    void source_keepsTheWhitelistedNamespacesWhileSharingIdlePowerAmongAllContainers() throws WombatSourceException
    {
        PrometheusClient client = cluster();

        Map<String, KubernetesData> data = byContainer(sample(new KeplerSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of("shop"), WITH_IDLE_SHARE)));

        assertEquals(Set.of("worker", "sidecar"), data.keySet());
        assertEquals(6.0 + 12.0, data.get("worker").power().totalWatts(), 1e-9);
    }

    @Test
    void source_skipsContainersWithoutAKnownPod() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        when(client.query(contains("kepler_pod_cpu_joules_total"))).thenReturn(vector(
            series(1, "pod_id", "p1", "pod_name", "busy-1", "pod_namespace", "shop")
        ));

        Map<String, KubernetesData> data = byContainer(sample(new KeplerSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset(Set.of(), WITH_IDLE_SHARE)));

        assertEquals(Set.of("worker", "sidecar"), data.keySet());
    }

    @Test
    void source_queriesOverTheTimeSinceTheLastPollWithAFloorOfOneMinute() throws WombatSourceException
    {
        assertTrue(powerQuery(HEARTBEAT.minusSeconds(300), Period.ZERO).contains("[300s:15s]"));
        assertTrue(powerQuery(HEARTBEAT.minusSeconds(20), Period.ZERO).contains("[60s:15s]"));
        // The monitor hands Instant.MIN on an asset's first poll
        assertTrue(powerQuery(Instant.MIN, Period.ofMinutes(2)).contains("[120s:15s]"));
        assertTrue(powerQuery(Instant.MIN, Period.ZERO).contains("[300s:15s]"));
    }

    @Test
    void source_selectsTheDeclaredZonesAndLabelsInEveryQuery() throws WombatSourceException
    {
        PrometheusClient client = cluster();
        Asset asset = asset(Set.of(), WITH_IDLE_SHARE, Set.of("package"), "cluster=\"paris\"", Period.ZERO);

        sample(new KeplerSource(client), HEARTBEAT, HEARTBEAT.minusSeconds(300), asset);

        ArgumentCaptor<String> queries = ArgumentCaptor.forClass(String.class);
        verify(client, atLeastOnce()).query(queries.capture());
        assertEquals(5, queries.getAllValues().size());
        for (String query : queries.getAllValues())
            assertTrue(query.contains(", cluster=\"paris\""), query);
        assertTrue(queries.getAllValues().stream().filter(query -> query.contains("zone=~")).allMatch(query -> query.contains("zone=~\"package\"")));
    }

    @Test
    void source_wrapsAnUnreachablePrometheus()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        Request request = Request.create(Request.HttpMethod.GET, "/", Map.of(), null, StandardCharsets.UTF_8, null);
        when(client.query(anyString())).thenThrow(new FeignException.ServiceUnavailable("down", request, null, Map.of()));
        KeplerSource source = new KeplerSource(client);
        Asset asset = asset(Set.of(), WITH_IDLE_SHARE);

        assertThrows(WombatSourceException.class, () -> sample(source, HEARTBEAT, HEARTBEAT.minusSeconds(300), asset));
    }

    private static String powerQuery(Instant lastActivation, Period period) throws WombatSourceException
    {
        PrometheusClient client = cluster();
        sample(new KeplerSource(client), HEARTBEAT, lastActivation, asset(Set.of(), WITH_IDLE_SHARE, Set.of(), null, period));

        ArgumentCaptor<String> queries = ArgumentCaptor.forClass(String.class);
        verify(client, atLeastOnce()).query(queries.capture());
        return queries.getAllValues().stream()
            .filter(query -> query.contains("kepler_container_cpu_joules_total"))
            .findFirst()
            .orElseThrow();
    }

    private static Map<String, KubernetesData> byContainer(List<MetricData> data)
    {
        return data.stream()
            .map(KubernetesData.class::cast)
            .collect(Collectors.toMap(KubernetesData::serviceId, sample -> sample));
    }

    /*
     * One node running a two-container pod in "shop" and a kube-system pod, using 1.0 core between them, with 20 W of
     * idle power to share.
     */
    private static PrometheusClient cluster()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(contains("kepler_pod_cpu_joules_total"))).thenReturn(vector(
            series(1, "pod_id", "p1", "pod_name", "busy-1", "pod_namespace", "shop"),
            series(1, "pod_id", "p2", "pod_name", "coredns-1", "pod_namespace", "kube-system")
        ));
        when(client.query(contains("kepler_container_cpu_seconds_total"))).thenReturn(vector(
            series(0.6, "node_name", "n1", "pod_id", "p1", "container_name", "worker"),
            series(0.2, "node_name", "n1", "pod_id", "p1", "container_name", "sidecar"),
            series(0.2, "node_name", "n1", "pod_id", "p2", "container_name", "coredns")
        ));
        when(client.query(contains("kepler_container_cpu_joules_total"))).thenReturn(vector(
            series(6.0, "node_name", "n1", "pod_id", "p1", "container_name", "worker", "zone", "package"),
            series(1.0, "node_name", "n1", "pod_id", "p1", "container_name", "sidecar", "zone", "package"),
            series(0.5, "node_name", "n1", "pod_id", "p2", "container_name", "coredns", "zone", "package")
        ));
        when(client.query(contains("kepler_node_cpu_idle_joules_total"))).thenReturn(vector(
            series(20.0, "node_name", "n1", "zone", "package")
        ));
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

    private static Asset asset(Set<String> namespaces, KeplerSettings.PowerMode powerMode)
    {
        return asset(namespaces, powerMode, Set.of(), null, Period.ZERO);
    }

    private static Asset asset(Set<String> namespaces, KeplerSettings.PowerMode powerMode, Set<String> zones, String selector, Period period)
    {
        return Asset.of(AssetIdentity.of("cluster", "prod", KeplerModule.TYPE), KeplerModule.TYPE, new KeplerBareServerProfile(
                Country.FRANCE,
                Lifetime.ofYears(5),
                new BareServerProfile.CPU(2, 24, 2, null),
                new BareServerProfile.RAM(8, 32),
                null, null, null,
                1
            ), new KeplerSettings("http://prometheus", null, null, null, namespaces, selector, zones, powerMode, period));
    }

    private static List<MetricData> sample(KeplerSource source, Instant heartbeat, Instant lastActivation, Asset asset) throws WombatSourceException
    {
        return source.source(asset.identity(), asset.profile(), asset.settings(), heartbeat, lastActivation);
    }
}
