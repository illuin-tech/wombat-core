package tech.illuin.wombat.module.kepler.profile;

import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.label;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.results;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.sample;

/**
 * The CPUs and GPUs of a node, as Kepler exports them from {@code /proc/cpuinfo} ({@code kepler_node_cpu_info}, one
 * series per logical CPU) and from its GPU meter ({@code kepler_node_gpu_info}, one series per GPU).
 *
 * @param processors     the node's logical CPUs
 * @param sockets        the node's processors, null when {@code /proc/cpuinfo} tells no {@code physical id} (e.g. on ARM)
 * @param coresPerSocket the cores of a processor, null when unknown
 * @param threadsPerCore the hardware threads of a core, null when unknown
 * @param model          the processor model, cleaned up to Boavizta's naming, null when unknown
 * @param gpus           the node's GPUs
 * @param gpuModel       the GPU model, null when there is none or it is unknown
 */
public record KeplerNodeHardware(
    int processors,
    Integer sockets,
    Integer coresPerSocket,
    Integer threadsPerCore,
    String model,
    int gpus,
    String gpuModel
) {
    /* Boavizta matches "Intel Xeon Gold 6342" but not "Intel(R) Xeon(R) Gold 6342 CPU @ 2.80GHz" */
    private static final List<Pattern> CPU_NAME_NOISE = List.of(
        Pattern.compile("\\((R|TM|tm)\\)"),
        Pattern.compile("\\s@.*$"),
        Pattern.compile("\\bCPU\\b"),
        Pattern.compile("\\b\\d+-Core Processor\\b")
    );

    /**
     * @return the processors of a node of this kind, the topology {@code fallback} tells when Kepler does not
     */
    public BareServerProfile.CPU cpu(BareServerProfile.CPU fallback)
    {
        String name = this.model != null ? this.model : fallback.name();
        if (this.sockets == null || this.coresPerSocket == null || this.threadsPerCore == null)
            return new BareServerProfile.CPU(fallback.units(), fallback.coreUnits(), fallback.threadsPerCore(), name);
        return new BareServerProfile.CPU(this.sockets, this.coresPerSocket, this.threadsPerCore, name);
    }

    /**
     * @return the GPUs of a node of this kind, null when it has none
     */
    public BareServerProfile.GPU gpu()
    {
        return this.gpus > 0 ? new BareServerProfile.GPU(this.gpus, this.gpuModel) : null;
    }

    /**
     * @param cpuInfo the answer to {@code count by (node_name, model_name, physical_id, core_id) (kepler_node_cpu_info)}
     * @param gpuInfo the answer to {@code count by (node_name, gpu_name) (kepler_node_gpu_info)}
     * @return the hardware of each node reporting its CPUs, by node name
     */
    public static Map<String, KeplerNodeHardware> read(PrometheusQueryResponse cpuInfo, PrometheusQueryResponse gpuInfo)
    {
        Map<String, List<PrometheusQueryResponse.Result>> cpusByNode = results(cpuInfo).stream()
            .collect(Collectors.groupingBy(result -> label(result, "node_name"), TreeMap::new, Collectors.toList()));
        Map<String, List<PrometheusQueryResponse.Result>> gpusByNode = results(gpuInfo).stream()
            .collect(Collectors.groupingBy(result -> label(result, "node_name")));

        Map<String, KeplerNodeHardware> hardware = new TreeMap<>();
        cpusByNode.forEach((node, cpus) -> hardware.put(node, of(cpus, gpusByNode.getOrDefault(node, List.of()))));
        return hardware;
    }

    /**
     * @return {@code raw} without the trademarks, frequency and core count {@code /proc/cpuinfo} adds to the model name
     */
    public static String cleanCpuName(String raw)
    {
        String name = raw;
        for (Pattern noise : CPU_NAME_NOISE)
            name = noise.matcher(name).replaceAll("");
        return name.replaceAll("\\s+", " ").trim();
    }

    /**
     * @return the most common hardware among {@code nodes} with its number of nodes, the first node's on a tie; empty when there is none
     */
    static Optional<Map.Entry<KeplerNodeHardware, Long>> dominant(Map<String, KeplerNodeHardware> nodes)
    {
        return nodes.values().stream()
            .collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting()))
            .entrySet().stream()
            .max(Map.Entry.comparingByValue());
    }

    private static KeplerNodeHardware of(List<PrometheusQueryResponse.Result> cpus, List<PrometheusQueryResponse.Result> gpus)
    {
        int processors = 0;
        Set<String> sockets = new HashSet<>();
        Set<String> cores = new HashSet<>();
        Map<String, Integer> models = new HashMap<>();
        boolean topology = true;
        for (PrometheusQueryResponse.Result cpu : cpus)
        {
            int count = sample(cpu).orElse(0.0).intValue();
            processors += count;
            String socket = label(cpu, "physical_id");
            String core = label(cpu, "core_id");
            topology &= !socket.isEmpty() && !core.isEmpty();
            sockets.add(socket);
            cores.add(socket + "/" + core);
            if (!label(cpu, "model_name").isBlank())
                models.merge(cleanCpuName(label(cpu, "model_name")), count, Integer::sum);
        }

        Integer socketCount = null;
        Integer coresPerSocket = null;
        Integer threadsPerCore = null;
        if (topology && !cores.isEmpty() && cores.size() % sockets.size() == 0 && processors % cores.size() == 0)
        {
            socketCount = sockets.size();
            coresPerSocket = cores.size() / sockets.size();
            threadsPerCore = processors / cores.size();
        }

        int gpuCount = gpus.stream().mapToInt(gpu -> sample(gpu).orElse(0.0).intValue()).sum();
        return new KeplerNodeHardware(processors, socketCount, coresPerSocket, threadsPerCore, mostCommon(models), gpuCount, mostCommon(gpus.stream()
            .filter(gpu -> !label(gpu, "gpu_name").isBlank())
            .collect(Collectors.toMap(gpu -> label(gpu, "gpu_name"), gpu -> sample(gpu).orElse(0.0).intValue(), Integer::sum))
        ));
    }

    private static String mostCommon(Map<String, Integer> counts)
    {
        return counts.entrySet().stream()
            .max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
            .map(Map.Entry::getKey)
            .orElse(null);
    }
}
