package tech.illuin.wombat.module.kubernetes_metrics.activity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.kubernetes.CPUUsage;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ClusterInfo;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ContainerLocation;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.Versioned;

import java.util.*;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;

public class KubernetesActivityResolver implements WombatActivityResolver
{
    private final KubernetesMetricResolver metricResolver;
    private final AssetType type;

    private static final Logger logger = LoggerFactory.getLogger(KubernetesActivityResolver.class);

    /**
     * @param type the type of the asset this resolver is built for
     *                 whole family
     */
    public KubernetesActivityResolver(KubernetesMetricResolver metricResolver, AssetType type)
    {
        this.metricResolver = metricResolver;
        this.type = type;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.type().family() == ServiceFamily.KUBERNETES_CONTAINER;
    }

    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<AssetProfile> profile, Versioned<Settings> settings, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        List<String> assetIds = List.of(identity.id());
        Set<String> serviceIds = filter == null ? Set.of() : filter.filterServiceIds(identity);
        ActivityRegime regime = this.type.regime();

        List<TimeRange> slots = range.split();

        Map<Long, Double> cpuPerSlot = this.metricResolver.averageCpuPerBucket(range, assetIds);
        if (cpuPerSlot.isEmpty())
            return Optional.empty();

        Map<Long, Map<String, Double>> sharesPerSlot = this.metricResolver.containerSharesPerBucket(range, assetIds);
        Map<String, ClusterInfo> containerLocations = kept(toClusterInfo(this.metricResolver.containerLocations(range, assetIds)), serviceIds);
        Map<Long, PowerDraw> powerPerSlot = this.metricResolver.averagePowerPerBucket(range, assetIds);
        Map<Long, Map<String, Money>> spendPerSlot = this.metricResolver.spendPerBucket(range, assetIds);

        List<ActivityData> activities = slots.stream()
            .map(slot -> resolveSlot(regime, slot, serviceIds, cpuPerSlot, sharesPerSlot, containerLocations, powerPerSlot, spendPerSlot))
            .flatMap(Optional::stream)
            .toList();

        return activities.isEmpty()
            ? Optional.empty()
            : Optional.of(new AssetActivity(identity, activities));
    }

    private static Optional<ActivityData> resolveSlot(
        ActivityRegime regime,
        TimeRange range,
        Set<String> serviceIds,
        Map<Long, Double> cpuPerSlot,
        Map<Long, Map<String, Double>> sharesPerSlot,
        Map<String, ClusterInfo> containerLocations,
        Map<Long, PowerDraw> powerPerSlot,
        Map<Long, Map<String, Money>> spendPerSlot
    ) {
        long start = toEpochMs(range.start());

        return Optional.ofNullable(cpuPerSlot.get(start))
            .map(cpuUsage -> new KubernetesActivityData(
                regime,
                range,
                CPUUsage.nanocores(cpuUsage),
                kept(sharesPerSlot.getOrDefault(start, Map.of()), serviceIds),
                containerLocations,
                powerPerSlot.getOrDefault(start, PowerDraw.NONE),
                kept(spendPerSlot.getOrDefault(start, Map.of()), serviceIds)
            ));
    }

    /* A filter naming no service keeps every container */
    private static <V> Map<String, V> kept(Map<String, V> perContainer, Set<String> serviceIds)
    {
        if (serviceIds.isEmpty())
            return perContainer;

        Map<String, V> kept = new LinkedHashMap<>(perContainer);
        kept.keySet().retainAll(serviceIds);
        return kept;
    }

    private static Map<String, ClusterInfo> toClusterInfo(Map<String, List<ContainerLocation>> locations)
    {
        Map<String, ClusterInfo> mapped = new LinkedHashMap<>();
        locations.forEach((containerId, containerLocations) -> {
            if (containerLocations.isEmpty())
                return;
            if (containerLocations.size() > 1)
                logger.warn("Container {} reported {} locations, keeping the first one", containerId, containerLocations.size());

            ContainerLocation location = containerLocations.getFirst();
            mapped.put(containerId, new ClusterInfo(location.clusterId(), location.namespace()));
        });
        return mapped;
    }
}
