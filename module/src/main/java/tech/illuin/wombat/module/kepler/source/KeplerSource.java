package tech.illuin.wombat.module.kepler.source;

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
import tech.illuin.wombat.module.kepler.KeplerSettings;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.label;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.results;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.sample;

/**
 * Samples, per container, the CPU usage and electric power Kepler attributed to it over the window since the last poll.
 * <p>
 * Kepler's counters are read through {@code max by (…)} on the labels that identify a container: this merges the
 * {@code running} series with the single {@code terminated} sample a finished container ends on, and the series of a
 * restarted Kepler pod, whose reset {@code rate()} then handles.
 */
public class KeplerSource implements WombatSource
{
    private final PrometheusClient client;

    private static final double NANOCORES_PER_CORE = 1_000_000_000.0;
    /* rate() needs two scrapes in its window: Kepler's ServiceMonitor scrapes every 30s */
    private static final Duration MIN_WINDOW = Duration.ofMinutes(1);
    /* The first poll has no previous one to start from: Prometheus' own lookback */
    private static final Duration FIRST_WINDOW = Duration.ofMinutes(5);
    private static final String STEP = "15s";
    private static final String POWER = "sum by (node_name, pod_id, container_name, zone) (rate((max by (node_name, pod_id, container_id, container_name, zone) "
        + "(kepler_container_cpu_joules_total{zone=~\"%s\", pod_id!=\"\"%s}))[%s:" + STEP + "]))";
    /* Per GPU, which the series of a container using several are told apart by: they add up */
    private static final String GPU = "sum by (node_name, pod_id, container_name) (rate((max by (node_name, pod_id, container_id, container_name, gpu) "
        + "(kepler_container_gpu_joules_total{pod_id!=\"\"%s}))[%s:" + STEP + "]))";
    private static final String CPU = "sum by (node_name, pod_id, container_name) (rate((max by (node_name, pod_id, container_id, container_name) "
        + "(kepler_container_cpu_seconds_total{pod_id!=\"\"%s}))[%s:" + STEP + "]))";
    private static final String IDLE = "sum by (node_name, zone) (rate((max by (node_name, zone) "
        + "(kepler_node_cpu_idle_joules_total{zone=~\"%s\"%s}))[%s:" + STEP + "]))";
    /* Over the whole window, so that pods which finished within it keep their name */
    private static final String PODS = "max by (pod_id, pod_name, pod_namespace) (max_over_time(kepler_pod_cpu_joules_total{pod_id!=\"\"%s}[%s]))";
    /* RAPL's core and uncore are parts of the package, and psys holds the whole platform */
    private static final Map<String, PowerComponent> ZONE_COMPONENTS = Map.of(
        "package", PowerComponent.CPU,
        "core", PowerComponent.CPU,
        "uncore", PowerComponent.CPU,
        "dram", PowerComponent.MEMORY,
        "psys", PowerComponent.PLATFORM
    );

    private static final Logger logger = LoggerFactory.getLogger(KeplerSource.class);

    public KeplerSource(PrometheusClient client)
    {
        this.client = client;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof KeplerSettings;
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
        KeplerSettings settings = (KeplerSettings) declared;
        String window = window(heartbeat, lastActivation, settings.period()).toSeconds() + "s";
        String zones = String.join("|", settings.zones().stream().sorted().toList());
        String selector = settings.selector() == null || settings.selector().isBlank() ? "" : ", " + settings.selector();

        logger.trace("Sampling Kepler metrics over {} for asset {}", window, identity.id());

        Map<String, Pod> pods = new HashMap<>();
        Map<ContainerKey, Double> cpu;
        Map<ContainerKey, Map<PowerComponent, Double>> active;
        Map<String, Map<PowerComponent, Double>> idle;
        try {
            for (PrometheusQueryResponse.Result result : results(this.query(PODS.formatted(selector, window), identity)))
                pods.put(label(result, "pod_id"), new Pod(label(result, "pod_name"), label(result, "pod_namespace")));
            cpu = byContainer(this.query(CPU.formatted(selector, window), identity));
            active = byContainerComponent(this.query(POWER.formatted(zones, selector, window), identity), result -> ZONE_COMPONENTS.get(label(result, "zone")));
            /* The platform's power holds the GPUs' */
            if (!settings.zones().contains("psys"))
                byContainerComponent(this.query(GPU.formatted(selector, window), identity), result -> PowerComponent.GPU)
                    .forEach((container, watts) -> active.computeIfAbsent(container, key -> new EnumMap<>(PowerComponent.class)).putAll(watts));
            idle = settings.powerMode() == KeplerSettings.PowerMode.WITH_IDLE_SHARE
                ? byNodeComponent(this.query(IDLE.formatted(zones, selector, window), identity))
                : Map.of();
        }
        catch (FeignException | MissingSecretException e) {
            throw new WombatSourceException("Prometheus query failed for asset " + identity.id() + ": " + e.getMessage(), e);
        }

        return this.outputToTarget(identity, settings, pods, cpu, active, idle);
    }

    private PrometheusQueryResponse query(String query, AssetIdentity identity)
    {
        logger.trace("Querying Prometheus for asset {}: {}", identity.id(), query);
        return this.client.query(query);
    }

    private List<MetricData> outputToTarget(
        AssetIdentity identity,
        KeplerSettings settings,
        Map<String, Pod> pods,
        Map<ContainerKey, Double> cpu,
        Map<ContainerKey, Map<PowerComponent, Double>> active,
        Map<String, Map<PowerComponent, Double>> idle
    ) {
        Map<String, Double> cpuPerNode = new HashMap<>();
        cpu.forEach((key, cores) -> cpuPerNode.merge(key.node(), cores, Double::sum));

        Set<ContainerKey> containers = new LinkedHashSet<>(cpu.keySet());
        containers.addAll(active.keySet());

        List<MetricData> metricData = new ArrayList<>();
        for (ContainerKey container : containers)
        {
            Pod pod = pods.get(container.podId());
            if (pod == null || (!settings.namespaces().isEmpty() && !settings.namespaces().contains(pod.namespace())))
                continue;

            double cores = cpu.getOrDefault(container, 0.0);
            double nodeCores = cpuPerNode.getOrDefault(container.node(), 0.0);
            List<PowerDraw.Part> parts = new ArrayList<>();
            active.getOrDefault(container, Map.of()).forEach((component, watts) -> parts.add(PowerDraw.Part.of(component, PowerState.ACTIVE_ONLY, watts)));
            if (nodeCores > 0)
                idle.getOrDefault(container.node(), Map.of()).forEach((component, watts) -> parts.add(PowerDraw.Part.of(component, PowerState.IDLE_ONLY, watts * cores / nodeCores)));

            metricData.add(new KubernetesData(
                container.name(),
                identity.id(),
                pod.namespace(),
                pod.name(),
                cores * NANOCORES_PER_CORE,
                0.0,
                new PowerDraw(parts),
                Money.NONE
            ));
        }

        logger.trace("Recording metrics for {} containers of asset {}", metricData.size(), identity.id());
        return metricData;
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

    private static Map<ContainerKey, Double> byContainer(PrometheusQueryResponse response)
    {
        Map<ContainerKey, Double> values = new HashMap<>();
        for (PrometheusQueryResponse.Result result : results(response))
        {
            ContainerKey key = new ContainerKey(label(result, "node_name"), label(result, "pod_id"), label(result, "container_name"));
            sample(result).ifPresent(value -> values.put(key, Math.max(0.0, value)));
        }
        return values;
    }

    /* Zones of the same component, e.g. core and uncore, add up */
    private static Map<ContainerKey, Map<PowerComponent, Double>> byContainerComponent(
        PrometheusQueryResponse response,
        Function<PrometheusQueryResponse.Result, PowerComponent> component
    ) {
        Map<ContainerKey, Map<PowerComponent, Double>> values = new HashMap<>();
        for (PrometheusQueryResponse.Result result : results(response))
        {
            ContainerKey key = new ContainerKey(label(result, "node_name"), label(result, "pod_id"), label(result, "container_name"));
            PowerComponent of = component.apply(result);
            if (of != null)
                sample(result).ifPresent(value -> values.computeIfAbsent(key, k -> new EnumMap<>(PowerComponent.class)).merge(of, Math.max(0.0, value), Double::sum));
        }
        return values;
    }

    private static Map<String, Map<PowerComponent, Double>> byNodeComponent(PrometheusQueryResponse response)
    {
        Map<String, Map<PowerComponent, Double>> values = new HashMap<>();
        for (PrometheusQueryResponse.Result result : results(response))
        {
            PowerComponent component = ZONE_COMPONENTS.get(label(result, "zone"));
            if (component != null)
                sample(result).ifPresent(value -> values.computeIfAbsent(label(result, "node_name"), k -> new EnumMap<>(PowerComponent.class)).merge(component, Math.max(0.0, value), Double::sum));
        }
        return values;
    }

    private record ContainerKey(String node, String podId, String name) {}

    private record Pod(String name, String namespace) {}
}
