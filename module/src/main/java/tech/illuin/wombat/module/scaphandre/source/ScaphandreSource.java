package tech.illuin.wombat.module.scaphandre.source;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.core.source.WombatSourceException;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.module.scaphandre.ScaphandreSettings;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.label;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.matchers;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.results;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.sample;

/**
 * Samples, per container, the CPU usage and electric power Scaphandre attributed to its processes over the window since
 * the last poll, named after the containers kube-state-metrics exports.
 * <p>
 * Scaphandre gives a process its host's power times the process' share of the host's CPU capacity: the host's power over
 * the process' CPU time, which is what {@link PowerState#ACTIVE_ONLY} holds. Each container's power is one such part,
 * covering the platform when the host reads RAPL's psys, otherwise the CPU and, when the host has a {@code dram} domain,
 * the memory. With {@link ScaphandreSettings.PowerMode#WITH_HOST_SHARE}, a {@link PowerState#IDLE_ONLY} part adds the
 * container's share of the power Scaphandre attributes to no container.
 * <p>
 * Its metrics are gauges computed at each scrape, and processes come and go: a container's average is the sum of its
 * processes' samples over the number of its host's scrapes, so that a scrape without the container counts as zero.
 */
public class ScaphandreSource implements WombatSource
{
    private final PrometheusClient client;

    private static final double NANOCORES_PER_CORE = 1_000_000_000.0;
    private static final double MICROWATTS_PER_WATT = 1_000_000.0;
    private static final double PERCENT = 100.0;
    /* Two of Scaphandre's scrapes at least, every 15 to 60 s */
    private static final Duration MIN_WINDOW = Duration.ofMinutes(1);
    /* The first poll has no previous one to start from: Prometheus' own lookback */
    private static final Duration FIRST_WINDOW = Duration.ofMinutes(5);
    private static final String PSYS = "powercap_rapl_psys";
    private static final String SCRAPES = "sum by (instance) (count_over_time(scaph_host_power_microwatts{%s}[%s]))";
    private static final String PER_CONTAINER = "sum by (instance, kubernetes_node_name, container_id) (sum_over_time(%s{%s}[%s])) / on (instance) group_left " + SCRAPES;
    private static final String HOST_POWER = "avg_over_time(scaph_host_power_microwatts{%s}[%s])";
    private static final String COVERAGE = "max by (instance, value_source, domain_name) (last_over_time({__name__=~\"scaph_host_energy_microjoules|scaph_domain_power_microwatts\"%s}[%s]))";
    /* Over the whole window, so that containers which finished within it keep their name */
    private static final String CONTAINERS = "max by (namespace, pod, container, container_id) (max_over_time(kube_pod_container_info{%s}[%s]))";
    private static final String CAPACITY = "max by (node) (kube_node_status_capacity{%s})";

    private static final Logger logger = LoggerFactory.getLogger(ScaphandreSource.class);

    public ScaphandreSource(PrometheusClient client)
    {
        this.client = client;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof ScaphandreSettings;
    }

    @Override
    public List<MetricData> source(
        AssetIdentity identity,
        Profile profile,
        Settings declared,
        Instant heartbeat,
        Instant lastActivation
    ) throws WombatSourceException
    {
        ScaphandreSettings settings = (ScaphandreSettings) declared;
        String window = window(heartbeat, lastActivation, settings.period()).toSeconds() + "s";
        String selector = settings.selector();
        String processes = matchers("container_scheduler=\"kubernetes\"", "container_id!=\"\"", selector);

        logger.trace("Sampling Scaphandre metrics over {} for asset {}", window, identity.id());

        Map<String, Container> containers = new HashMap<>();
        Map<String, Double> capacities = new HashMap<>();
        Map<ProcessKey, Double> cpuPercent;
        Map<ProcessKey, Double> microwatts;
        Map<String, Set<PowerComponent>> coverage;
        Map<String, Double> hostMicrowatts;
        try {
            for (PrometheusQueryResponse.Result result : results(this.query(CONTAINERS.formatted(matchers("container_id!=\"\"", selector), window), identity)))
                containers.put(withoutRuntime(label(result, "container_id")), new Container(label(result, "namespace"), label(result, "pod"), label(result, "container")));
            for (PrometheusQueryResponse.Result result : results(this.query(CAPACITY.formatted(matchers("resource=\"cpu\"", selector)), identity)))
                sample(result).ifPresent(cores -> capacities.put(label(result, "node"), cores));
            String scrapes = matchers(selector);
            cpuPercent = byProcess(this.query(PER_CONTAINER.formatted("scaph_process_cpu_usage_percentage", processes, window, scrapes, window), identity));
            microwatts = byProcess(this.query(PER_CONTAINER.formatted("scaph_process_power_consumption_microwatts", processes, window, scrapes, window), identity));
            coverage = coverage(this.query(COVERAGE.formatted(selector == null || selector.isBlank() ? "" : ", " + selector, window), identity));
            hostMicrowatts = settings.powerMode() == ScaphandreSettings.PowerMode.WITH_HOST_SHARE
                ? byInstance(this.query(HOST_POWER.formatted(scrapes, window), identity))
                : Map.of();
        }
        catch (FeignException | MissingSecretException e) {
            throw new WombatSourceException("Prometheus query failed for asset " + identity.id() + ": " + e.getMessage(), e);
        }

        return this.outputToTarget(identity, settings, containers, capacities, cpuPercent, microwatts, coverage, hostMicrowatts);
    }

    private PrometheusQueryResponse query(String query, AssetIdentity identity)
    {
        logger.trace("Querying Prometheus for asset {}: {}", identity.id(), query);
        return this.client.query(query);
    }

    private List<MetricData> outputToTarget(
        AssetIdentity identity,
        ScaphandreSettings settings,
        Map<String, Container> containers,
        Map<String, Double> capacities,
        Map<ProcessKey, Double> cpuPercent,
        Map<ProcessKey, Double> microwatts,
        Map<String, Set<PowerComponent>> coverage,
        Map<String, Double> hostMicrowatts
    ) {
        Set<ProcessKey> keys = new LinkedHashSet<>(cpuPercent.keySet());
        keys.addAll(microwatts.keySet());

        /* What the host's containers use and are given, for the share of its unattributed power */
        Map<String, Double> coresPerInstance = new HashMap<>();
        Map<String, Double> microwattsPerInstance = new HashMap<>();
        Map<ProcessKey, Double> cores = new HashMap<>();
        Set<String> unsized = new TreeSet<>();
        for (ProcessKey key : keys)
        {
            if (!capacities.containsKey(key.node()))
                unsized.add(key.node());
            double used = cpuPercent.getOrDefault(key, 0.0) / PERCENT * capacities.getOrDefault(key.node(), 0.0);
            cores.put(key, used);
            coresPerInstance.merge(key.instance(), used, Double::sum);
            microwattsPerInstance.merge(key.instance(), microwatts.getOrDefault(key, 0.0), Double::sum);
        }
        /* Their containers then get no CPU share, hence no service impact nor share of the host's power */
        if (!unsized.isEmpty())
            logger.warn("Node(s) {} of asset {} have no CPU capacity in kube-state-metrics, recording no CPU usage for their containers", unsized, identity.id());

        Map<Container, Sample> samples = new LinkedHashMap<>();
        int unnamed = 0;
        for (ProcessKey key : keys)
        {
            Container container = containers.get(key.containerId());
            if (container == null)
            {
                unnamed++;
                continue;
            }
            if (!settings.namespaces().isEmpty() && !settings.namespaces().contains(container.namespace()))
                continue;

            double containerCores = cores.get(key);
            samples.merge(container, new Sample(containerCores, power(key, containerCores, microwatts, coverage, hostMicrowatts, coresPerInstance, microwattsPerInstance)), Sample::plus);
        }
        if (unnamed > 0)
            logger.debug("{} container(s) seen by Scaphandre for asset {} match no container of kube-state-metrics, leaving them out", unnamed, identity.id());

        List<MetricData> metricData = new ArrayList<>();
        samples.forEach((container, sample) -> metricData.add(new KubernetesData(
            container.name(),
            identity.id(),
            container.namespace(),
            container.pod(),
            sample.cores() * NANOCORES_PER_CORE,
            0.0,
            sample.power(),
            Money.NONE
        )));

        logger.trace("Recording metrics for {} containers of asset {}", metricData.size(), identity.id());
        return metricData;
    }

    /**
     * @return the power Scaphandre gave the process key, plus its share of the host's unattributed power when
     *         {@code hostMicrowatts} holds its host; none when Scaphandre gave it no power, e.g. before its host's second
     *         scrape
     */
    private static PowerDraw power(
        ProcessKey key,
        double cores,
        Map<ProcessKey, Double> microwatts,
        Map<String, Set<PowerComponent>> coverage,
        Map<String, Double> hostMicrowatts,
        Map<String, Double> coresPerInstance,
        Map<String, Double> microwattsPerInstance
    ) {
        if (!microwatts.containsKey(key))
            return PowerDraw.NONE;

        Set<PowerComponent> covers = coverage.getOrDefault(key.instance(), Set.of(PowerComponent.CPU));
        PowerDraw power = PowerDraw.of(new PowerDraw.Part(covers, PowerState.ACTIVE_ONLY, microwatts.get(key) / MICROWATTS_PER_WATT));
        double instanceCores = coresPerInstance.getOrDefault(key.instance(), 0.0);
        if (!hostMicrowatts.containsKey(key.instance()) || instanceCores <= 0)
            return power;

        double unattributed = Math.max(0.0, hostMicrowatts.get(key.instance()) - microwattsPerInstance.getOrDefault(key.instance(), 0.0));
        return power.plus(PowerDraw.of(new PowerDraw.Part(covers, PowerState.IDLE_ONLY, unattributed * cores / instanceCores / MICROWATTS_PER_WATT)));
    }

    private static Duration window(Instant heartbeat, Instant lastActivation, Period period)
    {
        Duration window;
        if (lastActivation != null && lastActivation.isAfter(Instant.MIN) && lastActivation.isBefore(heartbeat))
            window = Duration.between(lastActivation, heartbeat);
        else if (period != null && period.asDuration().isPositive())
            window = period.asDuration();
        else
            window = FIRST_WINDOW;
        return window.compareTo(MIN_WINDOW) < 0 ? MIN_WINDOW : window;
    }

    /* kube-state-metrics prefixes the ID with the runtime ("containerd://", "docker://"), Scaphandre does not */
    private static String withoutRuntime(String containerId)
    {
        int separator = containerId.indexOf("://");
        return separator < 0 ? containerId : containerId.substring(separator + 3);
    }

    private static Map<ProcessKey, Double> byProcess(PrometheusQueryResponse response)
    {
        Map<ProcessKey, Double> values = new HashMap<>();
        for (PrometheusQueryResponse.Result result : results(response))
        {
            ProcessKey key = new ProcessKey(label(result, "instance"), label(result, "kubernetes_node_name"), label(result, "container_id"));
            sample(result).ifPresent(value -> values.put(key, Math.max(0.0, value)));
        }
        return values;
    }

    private static Map<String, Double> byInstance(PrometheusQueryResponse response)
    {
        Map<String, Double> values = new HashMap<>();
        for (PrometheusQueryResponse.Result result : results(response))
            sample(result).ifPresent(value -> values.put(label(result, "instance"), Math.max(0.0, value)));
        return values;
    }

    /**
     * @return what each host's readings cover: psys is the whole platform, otherwise the packages and their dram domains
     */
    private static Map<String, Set<PowerComponent>> coverage(PrometheusQueryResponse response)
    {
        Map<String, Set<PowerComponent>> coverage = new HashMap<>();
        for (PrometheusQueryResponse.Result result : results(response))
        {
            Set<PowerComponent> covers = coverage.computeIfAbsent(label(result, "instance"), instance -> EnumSet.of(PowerComponent.CPU));
            if ("dram".equals(label(result, "domain_name")))
                covers.add(PowerComponent.MEMORY);
            if (PSYS.equals(label(result, "value_source")))
                covers.add(PowerComponent.PLATFORM);
        }
        coverage.values().forEach(covers -> {
            if (covers.contains(PowerComponent.PLATFORM))
                covers.retainAll(Set.of(PowerComponent.PLATFORM));
        });
        return coverage;
    }

    private record ProcessKey(String instance, String node, String containerId) {}

    private record Container(String namespace, String pod, String name) {}

    /* A container seen under several process keys, e.g. a StatefulSet pod moved to another node: each keeps its reading */
    private record Sample(double cores, PowerDraw power)
    {
        Sample plus(Sample other)
        {
            return new Sample(this.cores + other.cores, this.power.plus(other.power));
        }
    }
}
