package tech.illuin.wombat.core.evaluation.impact.kubernetes;

import io.micrometer.core.instrument.MeterRegistry;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.persistence.micrometer.data.Aggregation;
import tech.illuin.wombat.core.source.persistence.micrometer.data.MetricGroup;
import tech.illuin.wombat.core.source.persistence.micrometer.data.TagGroup;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

public class MicrometerKubernetesMetricResolver implements KubernetesMetricResolver
{
    private final MeterRegistry registry;

    private static final Map<String, Aggregation> VALUES = Map.of(
        METRIC_K8S_CPU, Aggregation.MEAN,
        METRIC_K8S_RAM, Aggregation.MEAN
    );

    private static final Set<String> TAGS = Set.of(
        TAG_ENVIRONMENT, TAG_ASSET, TAG_ASSET_TYPE,
        TAG_SERVICE, TAG_K8S_CLUSTER, TAG_K8S_NAMESPACE, TAG_K8S_POD, TAG_K8S_CONTAINER
    );
    private static final Map<String, Aggregation> POWER_VALUES = Map.of(METRIC_K8S_POWER, Aggregation.MEAN);
    /* A container's power parts are told apart by what they cover and their state */
    private static final Set<String> POWER_TAGS = Stream.concat(TAGS.stream(), Stream.of(TAG_POWER_COVERS, TAG_POWER_STATE))
        .collect(Collectors.toUnmodifiableSet());
    private static final Map<String, Aggregation> SPEND_VALUES = Map.of(METRIC_K8S_SPEND, Aggregation.SUM);
    /* A container's spend is told apart by its currency */
    private static final Set<String> SPEND_TAGS = Stream.concat(TAGS.stream(), Stream.of(TAG_CURRENCY))
        .collect(Collectors.toUnmodifiableSet());

    public MicrometerKubernetesMetricResolver(MeterRegistry registry)
    {
        this.registry = registry;
    }

    @Override
    public Map<Long, Double> averageCpuPerBucket(TimeRange range, List<String> assetIds)
    {
        return totalCpu(gatherGroups(assetIds))
            .map(cpu -> perSlot(range, cpu))
            .orElse(Map.of());
    }

    @Override
    public Map<Long, Map<String, Double>> containerSharesPerBucket(TimeRange range, List<String> assetIds)
    {
        Map<String, Double> shares = containerShares(gatherGroups(assetIds));
        return shares.isEmpty() ? Map.of() : perSlot(range, shares);
    }

    private static Optional<Double> totalCpu(List<MetricGroup> groups)
    {
        List<Double> cpus = groups.stream()
            .map(g -> g.value(METRIC_K8S_CPU))
            .flatMap(Optional::stream)
            .toList();

        if (cpus.isEmpty())
            return Optional.empty();

        double totalCpu = cpus.stream()
            .mapToDouble(Double::doubleValue)
            .sum();

        return Optional.of(totalCpu);
    }

    private static Map<String, Double> containerShares(List<MetricGroup> groups)
    {
        Map<String, Double> cpuByContainer = new LinkedHashMap<>();
        double totalCpu = 0.0;

        for (MetricGroup group : groups)
        {
            String serviceId = group.tag(TAG_SERVICE).orElse(null);
            Optional<Double> cpu = group.value(METRIC_K8S_CPU);
            if (serviceId != null && cpu.isPresent())
            {
                cpuByContainer.merge(serviceId, cpu.get(), Double::sum);
                totalCpu += cpu.get();
            }
        }

        if (totalCpu <= 0.0)
            return Map.of();

        Map<String, Double> shares = new LinkedHashMap<>();
        for (var entry : cpuByContainer.entrySet())
            shares.put(entry.getKey(), entry.getValue() / totalCpu);

        return shares;
    }

    @Override
    public Map<String, List<ContainerLocation>> containerLocations(TimeRange range, List<String> assetIds)
    {
        List<MetricGroup> groups = gatherGroups(assetIds);
        Map<String, Set<ContainerLocation>> locations = new LinkedHashMap<>();

        for (MetricGroup group : groups)
        {
            String serviceId = group.tag(TAG_SERVICE).orElse(null);
            String cluster = group.tag(TAG_K8S_CLUSTER).orElse(null);
            String namespace = group.tag(TAG_K8S_NAMESPACE).orElse(null);

            if (serviceId != null && cluster != null && namespace != null)
            {
                locations.computeIfAbsent(serviceId, k -> new LinkedHashSet<>())
                    .add(new ContainerLocation(cluster, namespace));
            }
        }

        Map<String, List<ContainerLocation>> result = new LinkedHashMap<>();
        for (var entry : locations.entrySet())
            result.put(entry.getKey(), new ArrayList<>(entry.getValue()));

        return result;
    }

    @Override
    public Map<Long, PowerDraw> averagePowerPerBucket(TimeRange range, List<String> assetIds)
    {
        PowerDraw total = PowerDraw.NONE;
        for (MetricGroup group : this.gatherGroups(assetIds, POWER_TAGS, POWER_VALUES))
        {
            Optional<Double> watts = group.value(METRIC_K8S_POWER);
            if (watts.isEmpty())
                continue;
            Set<PowerComponent> covers = Arrays.stream(group.tag(TAG_POWER_COVERS).orElseThrow().split("\\+"))
                .map(PowerComponent::valueOf)
                .collect(Collectors.toSet());
            PowerState state = PowerState.valueOf(group.tag(TAG_POWER_STATE).orElseThrow());
            total = total.plus(PowerDraw.of(new PowerDraw.Part(covers, state, watts.get())));
        }
        return total.isEmpty() ? Map.of() : perSlot(range, total);
    }

    @Override
    public Map<Long, Map<String, Money>> spendPerBucket(TimeRange range, List<String> assetIds)
    {
        Map<String, Money> spend = new LinkedHashMap<>();
        for (MetricGroup group : this.gatherGroups(assetIds, SPEND_TAGS, SPEND_VALUES))
        {
            String serviceId = group.tag(TAG_SERVICE).orElse(null);
            Optional<Double> amount = group.value(METRIC_K8S_SPEND);
            if (serviceId == null || amount.isEmpty())
                continue;
            Currency currency = Currency.getInstance(group.tag(TAG_CURRENCY).orElseThrow());
            spend.merge(serviceId, Money.of(amount.get(), currency), Money::plus);
        }
        return spend.isEmpty() ? Map.of() : perSlot(range, spend);
    }

    private List<MetricGroup> gatherGroups(List<String> assetIds)
    {
        return this.gatherGroups(assetIds, TAGS, VALUES);
    }

    private List<MetricGroup> gatherGroups(List<String> assetIds, Set<String> tags, Map<String, Aggregation> values)
    {
        Map<TagGroup, MetricGroup> groups = new HashMap<>();
        for (var meter : this.registry.getMeters())
        {
            TagGroup.from(meter.getId(), tags)
                .filter(tg -> assetIds.isEmpty() || assetIds.contains(tg.get(TAG_ASSET)))
                .map(tg -> groups.computeIfAbsent(tg, MetricGroup::new))
                .ifPresent(mg -> mg.recordValues(meter, values));
        }
        return new ArrayList<>(groups.values());
    }

    private static <V> Map<Long, V> perSlot(TimeRange range, V value)
    {
        Map<Long, V> perSlot = new LinkedHashMap<>();
        range.split().forEach(slot -> perSlot.put(toEpochMs(slot.start()), value));
        return perSlot;
    }
}
