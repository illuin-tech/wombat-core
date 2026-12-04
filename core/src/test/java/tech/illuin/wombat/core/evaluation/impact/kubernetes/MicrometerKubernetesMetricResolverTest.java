package tech.illuin.wombat.core.evaluation.impact.kubernetes;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.persistence.WombatPersistenceException;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.KubernetesMapper;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.MappedMicrometerMetricPersister;
import tech.illuin.wombat.core.activity.commons.TimeRange;

import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

class MicrometerKubernetesMetricResolverTest
{
    private MeterRegistry registry;
    private MicrometerKubernetesMetricResolver resolver;

    private static final TimeRange HOUR = new TimeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(3600));

    @BeforeEach
    void setUp()
    {
        this.registry = new SimpleMeterRegistry();
        this.resolver = new MicrometerKubernetesMetricResolver(this.registry);
    }

    @Test
    void averageCpuPerBucket_returnsSumAcrossMatchingAssets()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-b", "cluster-1", "ns-1", "pod-2", 200.0, 1024.0);
        recordK8sMetric("asset-2", "service-c", "cluster-1", "ns-1", "pod-3", 300.0, 1024.0);

        assertEquals(Map.of(0L, 300.0), this.resolver.averageCpuPerBucket(HOUR, List.of("asset-1")));

        assertEquals(Map.of(0L, 600.0), this.resolver.averageCpuPerBucket(HOUR, List.of()));

        assertTrue(this.resolver.averageCpuPerBucket(HOUR, List.of("unknown")).isEmpty());
    }

    @Test
    void averageCpuPerBucket_emptyRegistry_returnsEmpty()
    {
        assertTrue(this.resolver.averageCpuPerBucket(HOUR, List.of("asset-1")).isEmpty());
    }

    @Test
    void averageCpuPerBucket_withOnlyNonCpuMetrics_returnsEmpty()
    {
        Tags tags = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, "asset-1",
            TAG_SERVICE, "service-a"
        );
        DistributionSummary.builder(METRIC_K8S_RAM)
            .tags(tags)
            .register(this.registry)
            .record(1024.0);

        assertTrue(this.resolver.averageCpuPerBucket(HOUR, List.of("asset-1")).isEmpty());
    }

    @Test
    void averageCpuPerBucket_withUnrelatedMeters_ignoresNonK8sMetrics()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 150.0, 1024.0);

        DistributionSummary.builder("unrelated.metric")
            .tags(Tags.of(TAG_ASSET, "asset-1"))
            .register(this.registry)
            .record(500.0);

        assertEquals(Map.of(0L, 150.0), this.resolver.averageCpuPerBucket(HOUR, List.of("asset-1")));
    }

    @Test
    void containerSharesPerBucket_computesNormalizedShares()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-2", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-b", "cluster-1", "ns-1", "pod-3", 200.0, 1024.0);

        Map<String, Double> shares = this.resolver.containerSharesPerBucket(HOUR, List.of("asset-1")).getOrDefault(0L, Map.of());
        assertEquals(2, shares.size());
        assertEquals(0.5, shares.get("service-a"));
        assertEquals(0.5, shares.get("service-b"));
    }

    @Test
    void containerSharesPerBucket_zeroCpu_returnsEmptyMap()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 0.0, 1024.0);

        Map<String, Double> shares = this.resolver.containerSharesPerBucket(HOUR, List.of("asset-1")).getOrDefault(0L, Map.of());
        assertTrue(shares.isEmpty());
    }

    @Test
    void containerSharesPerBucket_withMissingServiceTag_ignoresGroup()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);

        // Record a metric without TAG_SERVICE
        Tags tagsWithoutService = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, "asset-1",
            TAG_ASSET_TYPE, "k8s",
            TAG_K8S_CLUSTER, "cluster-1",
            TAG_K8S_NAMESPACE, "ns-1",
            TAG_K8S_POD, "pod-orphan",
            TAG_K8S_CONTAINER, "orphan"
        );
        DistributionSummary.builder(METRIC_K8S_CPU)
            .tags(tagsWithoutService)
            .register(this.registry)
            .record(100.0);

        Map<String, Double> shares = this.resolver.containerSharesPerBucket(HOUR, List.of("asset-1")).getOrDefault(0L, Map.of());
        assertEquals(1, shares.size());
        assertEquals(1.0, shares.get("service-a"));
    }

    @Test
    void containerSharesPerBucket_multiPodAggregationUnderSameService()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-2", 300.0, 1024.0);
        recordK8sMetric("asset-1", "service-b", "cluster-1", "ns-1", "pod-3", 100.0, 1024.0);

        Map<String, Double> shares = this.resolver.containerSharesPerBucket(HOUR, List.of("asset-1")).getOrDefault(0L, Map.of());
        assertEquals(2, shares.size());
        assertEquals(0.8, shares.get("service-a"), 1e-6);
        assertEquals(0.2, shares.get("service-b"), 1e-6);
    }

    /** The registry holds a snapshot rather than a history, so every slot of the range reads the same values. */
    @Test
    void perBucketValues_areTheSnapshotRepeatedForEverySlot()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-b", "cluster-1", "ns-1", "pod-2", 300.0, 1024.0);
        TimeRange range = new TimeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(3 * 3600), Duration.ofHours(1));

        assertEquals(Map.of(0L, 400.0, 3600_000L, 400.0, 7200_000L, 400.0), this.resolver.averageCpuPerBucket(range, List.of("asset-1")));
        Map<Long, Map<String, Double>> shares = this.resolver.containerSharesPerBucket(range, List.of("asset-1"));
        assertEquals(Set.of(0L, 3600_000L, 7200_000L), shares.keySet());
        assertEquals(0.75, shares.get(7200_000L).get("service-b"), 1e-6);
    }

    @Test
    void containerLocations_extractsDistinctLocations()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-2", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-a", "cluster-2", "ns-2", "pod-3", 100.0, 1024.0);

        Map<String, List<ContainerLocation>> locations = this.resolver.containerLocations(HOUR, List.of("asset-1"));
        assertEquals(1, locations.size());
        List<ContainerLocation> serviceALocations = locations.get("service-a");
        assertEquals(2, serviceALocations.size());
        assertTrue(serviceALocations.contains(new ContainerLocation("cluster-1", "ns-1")));
        assertTrue(serviceALocations.contains(new ContainerLocation("cluster-2", "ns-2")));
    }

    @Test
    void containerLocations_withMissingClusterOrNamespace_ignoresIncompleteTags()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);

        Tags missingCluster = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, "asset-1",
            TAG_SERVICE, "service-a",
            TAG_K8S_NAMESPACE, "ns-2"
        );
        DistributionSummary.builder(METRIC_K8S_CPU).tags(missingCluster).register(this.registry).record(100.0);

        Tags missingNamespace = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, "asset-1",
            TAG_SERVICE, "service-a",
            TAG_K8S_CLUSTER, "cluster-2"
        );
        DistributionSummary.builder(METRIC_K8S_CPU).tags(missingNamespace).register(this.registry).record(100.0);

        Tags missingService = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, "asset-1",
            TAG_K8S_CLUSTER, "cluster-3",
            TAG_K8S_NAMESPACE, "ns-3"
        );
        DistributionSummary.builder(METRIC_K8S_CPU).tags(missingService).register(this.registry).record(100.0);

        Map<String, List<ContainerLocation>> locations = this.resolver.containerLocations(HOUR, List.of("asset-1"));
        assertEquals(1, locations.size());
        List<ContainerLocation> serviceALocations = locations.get("service-a");
        assertEquals(1, serviceALocations.size());
        assertEquals(new ContainerLocation("cluster-1", "ns-1"), serviceALocations.getFirst());
    }

    @Test
    void containerLocations_multiServiceLocations()
    {
        recordK8sMetric("asset-1", "service-a", "cluster-1", "ns-1", "pod-1", 100.0, 1024.0);
        recordK8sMetric("asset-1", "service-b", "cluster-2", "ns-2", "pod-2", 100.0, 1024.0);

        Map<String, List<ContainerLocation>> locations = this.resolver.containerLocations(HOUR, List.of("asset-1"));
        assertEquals(2, locations.size());
        assertEquals(List.of(new ContainerLocation("cluster-1", "ns-1")), locations.get("service-a"));
        assertEquals(List.of(new ContainerLocation("cluster-2", "ns-2")), locations.get("service-b"));
    }

    /* Through the persister the core hands its metrics to, so that the mapper's tags and the resolver agree */
    @Test
    void averagePowerPerBucket_sumsTheContainersPartsAsPersisted() throws WombatPersistenceException
    {
        MappedMicrometerMetricPersister persister = new MappedMicrometerMetricPersister(this.registry, new KubernetesMapper());
        AssetType type = AssetType.of("tech.illuin", "wombat-module", "kepler", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
        persister.persist(AssetIdentity.of("asset-1", "env-1", type), type, List.of(
            new KubernetesData("worker", "c1", "shop", "busy-1", 5e8, 0.0, PowerDraw.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 10.0), PowerDraw.Part.of(PowerComponent.MEMORY, PowerState.ACTIVE_ONLY, 2.0)), Money.NONE),
            new KubernetesData("worker", "c1", "shop", "busy-2", 5e8, 0.0, PowerDraw.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 6.0)), Money.NONE),
            new KubernetesData("sidecar", "c1", "shop", "busy-1", 1e7, 0.0)
        ));
        recordK8sMetric("asset-2", "other", "c1", "ns", "pod", 100.0, 0.0);

        Map<Long, PowerDraw> power = this.resolver.averagePowerPerBucket(HOUR, List.of("asset-1"));

        assertEquals(Set.of(0L), power.keySet());
        assertEquals(Set.copyOf(List.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 16.0), PowerDraw.Part.of(PowerComponent.MEMORY, PowerState.ACTIVE_ONLY, 2.0))), Set.copyOf(power.get(0L).parts()));
        assertTrue(this.resolver.averagePowerPerBucket(HOUR, List.of("asset-2")).isEmpty());
        // The power meters, tagged per part, leave the CPU of the same containers as it was
        assertEquals(Map.of(0L, 5e8 + 5e8 + 1e7), this.resolver.averageCpuPerBucket(HOUR, List.of("asset-1")));
    }

    @Test
    void spendPerBucket_sumsEachContainerPerCurrencyAsPersisted() throws WombatPersistenceException
    {
        MappedMicrometerMetricPersister persister = new MappedMicrometerMetricPersister(this.registry, new KubernetesMapper());
        AssetType type = AssetType.of("tech.illuin", "wombat-module", "kubernetes-api", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
        persister.persist(AssetIdentity.of("asset-1", "env-1", type), type, List.of(
            new KubernetesData("worker", "c1", "shop", "busy-1", 5e8, 0.0, PowerDraw.NONE, Money.of(0.1, "EUR")),
            new KubernetesData("worker", "c1", "shop", "busy-2", 5e8, 0.0, PowerDraw.NONE, Money.of(0.2, "EUR").plus(Money.of(0.05, "USD"))),
            new KubernetesData("sidecar", "c1", "shop", "busy-1", 1e7, 0.0)
        ));

        Map<Long, Map<String, Money>> spend = this.resolver.spendPerBucket(HOUR, List.of("asset-1"));

        assertEquals(Set.of(0L), spend.keySet());
        assertEquals(Map.of("worker", Money.of(0.1 + 0.2, "EUR").plus(Money.of(0.05, "USD"))), spend.get(0L));
        assertTrue(this.resolver.spendPerBucket(HOUR, List.of("asset-2")).isEmpty());
    }

    /* Containers on nodes whose readings cover different hardware: an Intel node with a dram zone, an AMD node without */
    @Test
    void averagePowerPerBucket_keepsTheReadingsOfEachKindOfNode() throws WombatPersistenceException
    {
        MappedMicrometerMetricPersister persister = new MappedMicrometerMetricPersister(this.registry, new KubernetesMapper());
        AssetType type = AssetType.of("tech.illuin", "wombat-module", "scaphandre", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
        persister.persist(AssetIdentity.of("asset-1", "env-1", type), type, List.of(
            new KubernetesData("worker", "c1", "shop", "on-intel", 5e8, 0.0, PowerDraw.of(new PowerDraw.Part(Set.of(PowerComponent.CPU, PowerComponent.MEMORY), PowerState.ACTIVE_ONLY, 3.0)), Money.NONE),
            new KubernetesData("worker", "c1", "shop", "on-amd", 5e8, 0.0, PowerDraw.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 2.0)), Money.NONE)
        ));

        Map<Long, PowerDraw> power = this.resolver.averagePowerPerBucket(HOUR, List.of("asset-1"));

        assertEquals(Set.copyOf(List.of(
            new PowerDraw.Part(Set.of(PowerComponent.CPU, PowerComponent.MEMORY), PowerState.ACTIVE_ONLY, 3.0),
            PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 2.0)
        )), Set.copyOf(power.get(0L).parts()));
        assertEquals(5.0, power.get(0L).totalWatts());
    }

    private void recordK8sMetric(String assetId, String serviceId, String cluster, String namespace, String pod, double cpu, double ram)
    {
        Tags tags = Tags.of(
            TAG_ENVIRONMENT, "env-1",
            TAG_ASSET, assetId,
            TAG_ASSET_TYPE, "k8s",
            TAG_SERVICE, serviceId,
            TAG_K8S_CLUSTER, cluster,
            TAG_K8S_NAMESPACE, namespace,
            TAG_K8S_POD, pod,
            TAG_K8S_CONTAINER, serviceId
        );

        DistributionSummary.builder(METRIC_K8S_CPU)
            .tags(tags)
            .register(this.registry)
            .record(cpu);

        DistributionSummary.builder(METRIC_K8S_RAM)
            .tags(tags)
            .register(this.registry)
            .record(ram);
    }
}
