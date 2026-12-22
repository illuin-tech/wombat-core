package tech.illuin.wombat.module.kepler.profile;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KeplerNodeHardwareTest
{
    private static final BareServerProfile.CPU SIZED = new BareServerProfile.CPU(1, 48, 2, null);

    @Test
    void cleanCpuName_keepsWhatBoaviztaMatches()
    {
        assertEquals("Intel Xeon Gold 6342", KeplerNodeHardware.cleanCpuName("Intel(R) Xeon(R) Gold 6342 CPU @ 2.80GHz"));
        assertEquals("Intel Xeon E5-2680 v4", KeplerNodeHardware.cleanCpuName("Intel(R) Xeon(R) CPU E5-2680 v4 @ 2.40GHz"));
        assertEquals("Intel Core i7-8700", KeplerNodeHardware.cleanCpuName("Intel(R) Core(TM) i7-8700 CPU @ 3.20GHz"));
        assertEquals("AMD EPYC 7543", KeplerNodeHardware.cleanCpuName("AMD EPYC 7543 32-Core Processor"));
    }

    @Test
    void read_tellsTheTopologyFromSocketsAndCores()
    {
        Map<String, KeplerNodeHardware> nodes = KeplerNodeHardware.read(cpuInfo("n1", 2, 24, 2, "Intel(R) Xeon(R) Gold 6342 CPU @ 2.80GHz"), vector());

        KeplerNodeHardware hardware = nodes.get("n1");
        assertEquals(96, hardware.processors());
        assertEquals(new BareServerProfile.CPU(2, 24, 2, "Intel Xeon Gold 6342"), hardware.cpu(SIZED));
        assertNull(hardware.gpu());
    }

    @Test
    void read_keepsTheSizedTopologyWhenCpuinfoTellsNone()
    {
        // ARM's /proc/cpuinfo has no model name, physical id nor core id
        PrometheusQueryResponse arm = vector(
            series(4, "node_name", "n1", "model_name", "", "physical_id", "", "core_id", "")
        );

        KeplerNodeHardware hardware = KeplerNodeHardware.read(arm, vector()).get("n1");

        assertEquals(4, hardware.processors());
        assertEquals(SIZED, hardware.cpu(SIZED));
    }

    @Test
    void read_countsTheGpus()
    {
        PrometheusQueryResponse gpus = vector(series(2, "node_name", "n1", "gpu_name", "NVIDIA A100"));

        KeplerNodeHardware hardware = KeplerNodeHardware.read(cpuInfo("n1", 1, 8, 2, "AMD EPYC 7543 32-Core Processor"), gpus).get("n1");

        assertEquals(new BareServerProfile.GPU(2, "NVIDIA A100"), hardware.gpu());
    }

    @Test
    void dominant_isTheMostCommonKindWithItsNodeCount()
    {
        Map<String, KeplerNodeHardware> nodes = KeplerNodeHardware.read(merge(
            cpuInfo("a", 1, 8, 2, "AMD EPYC 7543 32-Core Processor"),
            cpuInfo("b", 2, 24, 2, "Intel Xeon Gold 6342"),
            cpuInfo("c", 2, 24, 2, "Intel Xeon Gold 6342")
        ), vector());

        Map.Entry<KeplerNodeHardware, Long> dominant = KeplerNodeHardware.dominant(nodes).orElseThrow();

        assertEquals(2L, dominant.getValue());
        assertEquals("Intel Xeon Gold 6342", dominant.getKey().model());
    }

    /**
     * @return the answer to {@code count by (node_name, model_name, physical_id, core_id) (kepler_node_cpu_info)} for a
     *         node of {@code sockets} × {@code cores} × {@code threads}
     */
    static PrometheusQueryResponse cpuInfo(String node, int sockets, int cores, int threads, String model)
    {
        List<PrometheusQueryResponse.Result> results = new ArrayList<>();
        for (int socket = 0; socket < sockets; socket++)
        {
            for (int core = 0; core < cores; core++)
                results.add(series(threads, "node_name", node, "model_name", model, "physical_id", String.valueOf(socket), "core_id", String.valueOf(core)));
        }
        return new PrometheusQueryResponse("success", new PrometheusQueryResponse.Data("vector", results));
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

    private static PrometheusQueryResponse merge(PrometheusQueryResponse... responses)
    {
        return vector(Arrays.stream(responses).flatMap(response -> response.data().result().stream()).toArray(PrometheusQueryResponse.Result[]::new));
    }
}
