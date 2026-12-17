package tech.illuin.wombat.module.kubernetes_metrics.activity;

import tech.illuin.wombat.core.asset.Versioned;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tech.illuin.wombat.core.activity.kubernetes.CPUUsage;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ClusterInfo;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ContainerLocation;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;

@ExtendWith(MockitoExtension.class)
class KubernetesActivityResolverTest
{
    @Mock
    private KubernetesMetricResolver metricResolver;

    @Mock
    private Asset asset;

    @Mock
    private AssetFilter filter;

    private KubernetesActivityResolver resolver;

    private final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private final Instant END = Instant.parse("2026-01-01T02:00:00Z");
    private final Duration RESOLUTION = Duration.ofHours(1);
    private final String ASSET_ID = "container-1";
    private final AssetType TYPE = type(ServiceFamily.KUBERNETES_CONTAINER);
    private final AssetIdentity IDENTITY = AssetIdentity.of(ASSET_ID, "env-1", TYPE.name());

    @BeforeEach
    void setUp()
    {
        resolver = new KubernetesActivityResolver(metricResolver, TYPE);
        lenient().when(asset.type()).thenReturn(TYPE);
    }

    @Test
    void accept_whenKubernetesContainer_returnsTrue()
    {

        assertTrue(resolver.accept(asset));
    }

    @Test
    void accept_whenNotKubernetesContainer_returnsFalse()
    {
        Arrays.stream(ServiceFamily.values())
            .filter(family -> family != ServiceFamily.KUBERNETES_CONTAINER)
            .forEach(family -> {
                when(asset.type()).thenReturn(type(family));
                assertFalse(resolver.accept(asset));
            });
    }

    @Test
    void resolve_whenAllSlotsHaveNoMetrics_returnsEmpty() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION);
        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.averageCpuPerBucket(any(), anyList())).thenReturn(Map.of());

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter);

        assertTrue(result.isEmpty());
        verify(metricResolver, never()).containerSharesPerBucket(any(), anyList());
    }

    @Test
    void resolve_whenMetricsAvailable_producesActivityDataPerTimeSlotFromGroupedQueries() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION); // Produces 2 slots of 1 hour
        Instant mid = START.plus(RESOLUTION);
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(mid);
        long t2 = toEpochMs(END);
        long step = RESOLUTION.toMillis();
        List<String> assetIds = List.of(ASSET_ID);

        when(asset.identity()).thenReturn(IDENTITY);
        /* "other" is outside the filter */
        when(filter.filterServiceIds(asset.identity())).thenReturn(Set.of(ASSET_ID));

        when(metricResolver.averageCpuPerBucket(range, assetIds)).thenReturn(Map.of(t0, 0.45, t1, 0.90));
        when(metricResolver.containerSharesPerBucket(range, assetIds)).thenReturn(Map.of(
            t0, Map.of(ASSET_ID, 0.5, "other", 0.5),
            t1, Map.of(ASSET_ID, 0.8, "other", 0.2)
        ));
        ContainerLocation location = mock(ContainerLocation.class);
        when(location.clusterId()).thenReturn("cluster-1");
        when(location.namespace()).thenReturn("ns-1");
        when(metricResolver.containerLocations(range, assetIds)).thenReturn(Map.of(ASSET_ID, List.of(location), "other", List.of(location)));
        when(metricResolver.spendPerBucket(range, assetIds)).thenReturn(Map.of(t0, Map.of(ASSET_ID, Money.of(1, "EUR"), "other", Money.of(2, "EUR"))));

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter);

        assertTrue(result.isPresent());
        AssetActivity activity = result.get();
        assertEquals(asset.identity(), activity.assetIdentity());
        assertEquals(2, activity.activity().size());

        // Validate Slot 1
        KubernetesActivityData data1 = (KubernetesActivityData) activity.activity().getFirst();
        assertEquals(START, data1.range().start());
        assertEquals(mid, data1.range().end());
        assertEquals(CPUUsage.nanocores(0.45), data1.cpuUsage());
        assertEquals(Map.of(ASSET_ID, 0.5), data1.containerShares());
        assertEquals(new ClusterInfo("cluster-1", "ns-1"), data1.containerLocations().get(ASSET_ID));
        assertEquals(Set.of(ASSET_ID), data1.containerLocations().keySet());
        assertEquals(Map.of(ASSET_ID, Money.of(1, "EUR")), data1.spend());

        // Validate Slot 2
        KubernetesActivityData data2 = (KubernetesActivityData) activity.activity().get(1);
        assertEquals(mid, data2.range().start());
        assertEquals(END, data2.range().end());
        assertEquals(CPUUsage.nanocores(0.90), data2.cpuUsage());
        assertEquals(Map.of(ASSET_ID, 0.8), data2.containerShares());
        assertEquals(new ClusterInfo("cluster-1", "ns-1"), data2.containerLocations().get(ASSET_ID));
        assertEquals(Set.of(ASSET_ID), data2.containerLocations().keySet());
        assertEquals(Map.of(), data2.spend());
    }

    @Test
    void resolve_whenSomeSlotsLackMetrics_omitsEmptySlotsOnly() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION); // 2 slots
        Instant mid = START.plus(RESOLUTION);
        long t0 = toEpochMs(START);
        long t2 = toEpochMs(END);
        long step = RESOLUTION.toMillis();
        List<String> assetIds = List.of(ASSET_ID);

        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.averageCpuPerBucket(range, assetIds)).thenReturn(Map.of(t0, 0.45));
        when(metricResolver.containerSharesPerBucket(range, assetIds)).thenReturn(Map.of());
        when(metricResolver.containerLocations(range, assetIds)).thenReturn(Map.of());

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);

        assertTrue(result.isPresent());
        assertEquals(1, result.get().activity().size());

        KubernetesActivityData data = (KubernetesActivityData) result.get().activity().getFirst();
        assertEquals(START, data.range().start());
        assertEquals(mid, data.range().end());
        assertEquals(CPUUsage.nanocores(0.45), data.cpuUsage());
        assertTrue(data.containerShares().isEmpty());
    }

    @Test
    void resolve_carriesThePowerMeasuredInEachSlot() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION); // 2 slots
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(START.plus(RESOLUTION));
        List<String> assetIds = List.of(ASSET_ID);
        PowerDraw measured = PowerDraw.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 12.0));

        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.averageCpuPerBucket(range, assetIds)).thenReturn(Map.of(t0, 0.45, t1, 0.90));
        when(metricResolver.averagePowerPerBucket(range, assetIds)).thenReturn(Map.of(t0, measured));

        List<ActivityData> activity = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null).orElseThrow().activity();

        assertEquals(measured, ((KubernetesActivityData) activity.get(0)).power());
        // A slot with no measured power is left to the impact methodology's model
        assertEquals(PowerDraw.NONE, ((KubernetesActivityData) activity.get(1)).power());
    }

    @Test
    void resolve_carriesTheSpendOfEachContainerInEachSlot() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END, RESOLUTION); // 2 slots
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(START.plus(RESOLUTION));
        List<String> assetIds = List.of(ASSET_ID);
        Map<String, Money> spend = Map.of("api", Money.of(0.12, "EUR"), "worker", Money.of(0.03, "USD"));

        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.averageCpuPerBucket(range, assetIds)).thenReturn(Map.of(t0, 0.45, t1, 0.90));
        when(metricResolver.spendPerBucket(range, assetIds)).thenReturn(Map.of(t0, spend));

        List<ActivityData> activity = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null).orElseThrow().activity();

        assertEquals(spend, ((KubernetesActivityData) activity.get(0)).spend());
        assertEquals(Map.of(), ((KubernetesActivityData) activity.get(1)).spend());
    }

    @Test
    void resolve_ignoresBucketsBeyondTheLastFullSlot() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, END.plus(Duration.ofMinutes(30)), RESOLUTION); // 2 full slots, the trailing half hour is dropped
        long t0 = toEpochMs(START);
        long t2 = toEpochMs(END);
        long step = RESOLUTION.toMillis();
        List<String> assetIds = List.of(ASSET_ID);

        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.averageCpuPerBucket(range, assetIds)).thenReturn(Map.of(t0, 0.45, t2, 0.90));
        when(metricResolver.containerSharesPerBucket(range, assetIds)).thenReturn(Map.of());
        when(metricResolver.containerLocations(range, assetIds)).thenReturn(Map.of());

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);

        assertEquals(1, result.orElseThrow().activity().size());
        assertEquals(START, result.get().activity().getFirst().range().start());
    }

    @Test
    void resolve_whenFilterIsNull_keepsEveryContainer() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION); // 1 slot
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(START.plus(RESOLUTION));
        long step = RESOLUTION.toMillis();
        List<String> assetIds = List.of(ASSET_ID);

        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.averageCpuPerBucket(range, assetIds)).thenReturn(Map.of(t0, 0.2));
        when(metricResolver.containerSharesPerBucket(range, assetIds)).thenReturn(Map.of(t0, Map.of(ASSET_ID, 0.5, "other", 0.5)));
        when(metricResolver.containerLocations(range, assetIds)).thenReturn(Map.of());

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);

        assertTrue(result.isPresent());
        KubernetesActivityData data = (KubernetesActivityData) result.get().activity().getFirst();
        assertEquals(Map.of(ASSET_ID, 0.5, "other", 0.5), data.containerShares());
    }

    @Test
    void resolve_containerLocations_ignoresEmptyAndKeepsFirstWhenMultiple() throws WombatActivityException
    {
        TimeRange range = new TimeRange(START, START.plus(RESOLUTION), RESOLUTION);
        long t0 = toEpochMs(START);
        long t1 = toEpochMs(START.plus(RESOLUTION));
        long step = RESOLUTION.toMillis();
        List<String> assetIds = List.of(ASSET_ID);

        when(asset.identity()).thenReturn(IDENTITY);
        when(metricResolver.averageCpuPerBucket(range, assetIds)).thenReturn(Map.of(t0, 0.5));
        when(metricResolver.containerSharesPerBucket(range, assetIds)).thenReturn(Map.of());

        ContainerLocation firstLocation = mock(ContainerLocation.class);
        when(firstLocation.clusterId()).thenReturn("cluster-first");
        when(firstLocation.namespace()).thenReturn("ns-first");

        ContainerLocation secondLocation = mock(ContainerLocation.class);

        Map<String, List<ContainerLocation>> reportedLocations = Map.of(
            "empty-container", List.of(),
            "multi-container", List.of(firstLocation, secondLocation)
        );

        when(metricResolver.containerLocations(range, assetIds)).thenReturn(reportedLocations);

        Optional<AssetActivity> result = resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);

        assertTrue(result.isPresent());
        KubernetesActivityData data = (KubernetesActivityData) result.get().activity().getFirst();
        Map<String, ClusterInfo> locations = data.containerLocations();

        assertFalse(locations.containsKey("empty-container"));
        assertTrue(locations.containsKey("multi-container"));
        assertEquals(new ClusterInfo("cluster-first", "ns-first"), locations.get("multi-container"));
    }

    private static AssetType type(ServiceFamily family)
    {
        return AssetType.of("test", "asset", ActivityRegime.MEASURED, family);
    }
}
