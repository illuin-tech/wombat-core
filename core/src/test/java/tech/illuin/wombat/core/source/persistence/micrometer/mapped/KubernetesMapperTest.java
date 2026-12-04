package tech.illuin.wombat.core.source.persistence.micrometer.mapped;

import io.micrometer.core.instrument.Tag;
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
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.MappedMicrometerMetricPersister.Value;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

class KubernetesMapperTest
{
    private static final AssetType TYPE_KUBERNETES = AssetType.of("tech.illuin", "wombat-module", "kubernetes-prometheus", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
    private static final AssetIdentity IDENTITY = AssetIdentity.of("asset-1", "env-1", TYPE_KUBERNETES);

    private final KubernetesMapper mapper = new KubernetesMapper();

    @Test
    void mapTags_includesClusterNamespacePodContainer()
    {
        KubernetesData data = new KubernetesData("container-1", "cluster-prod", "default", "pod-abc", 500_000_000.0, 1024.0 * 1024.0 * 512.0);
        List<Tag> tags = this.mapper.mapTags(IDENTITY, TYPE_KUBERNETES, data);

        assertTrue(tags.contains(Tag.of(TAG_ENVIRONMENT, "env-1")));
        assertTrue(tags.contains(Tag.of(TAG_ASSET, "asset-1")));
        assertTrue(tags.contains(Tag.of(TAG_ASSET_TYPE, TYPE_KUBERNETES.name())));
        assertTrue(tags.contains(Tag.of(TAG_SERVICE, "container-1")));
        assertTrue(tags.contains(Tag.of(TAG_K8S_CLUSTER, "cluster-prod")));
        assertTrue(tags.contains(Tag.of(TAG_K8S_NAMESPACE, "default")));
        assertTrue(tags.contains(Tag.of(TAG_K8S_POD, "pod-abc")));
        assertTrue(tags.contains(Tag.of(TAG_K8S_CONTAINER, "container-1")));
    }

    @Test
    void mapValues_mapsCpuAndRam()
    {
        KubernetesData data = new KubernetesData("container-1", "cluster-prod", "default", "pod-abc", 500_000_000.0, 1024.0 * 1024.0 * 512.0);
        Map<String, Double> values = this.mapper.mapValues(data).stream()
            .collect(Collectors.toMap(Value::key, Value::value));

        assertTrue(values.containsKey(METRIC_K8S_CPU));
        assertEquals(500_000_000.0, values.get(METRIC_K8S_CPU));
        assertTrue(values.containsKey(METRIC_K8S_RAM));
        assertEquals(1024.0 * 1024.0 * 512.0, values.get(METRIC_K8S_RAM));
        assertFalse(values.containsKey(METRIC_K8S_POWER));
    }

    @Test
    void mapValues_mapsEachPowerPartWithWhatItCovers()
    {
        PowerDraw power = PowerDraw.of(
            new PowerDraw.Part(Set.of(PowerComponent.MEMORY, PowerComponent.CPU), PowerState.ACTIVE_ONLY, 12.5),
            new PowerDraw.Part(Set.of(PowerComponent.MEMORY, PowerComponent.CPU), PowerState.IDLE_ONLY, 30.0)
        );
        KubernetesData data = new KubernetesData("container-1", "cluster-prod", "default", "pod-abc", 500_000_000.0, 0.0, power, Money.NONE);

        List<Value> values = this.mapper.mapValues(data).stream()
            .filter(value -> value.key().equals(METRIC_K8S_POWER))
            .toList();

        assertEquals(List.of(
            new Value(METRIC_K8S_POWER, 12.5, List.of(Tag.of(TAG_POWER_COVERS, "CPU+MEMORY"), Tag.of(TAG_POWER_STATE, "ACTIVE_ONLY"))),
            new Value(METRIC_K8S_POWER, 30.0, List.of(Tag.of(TAG_POWER_COVERS, "CPU+MEMORY"), Tag.of(TAG_POWER_STATE, "IDLE_ONLY")))
        ), values);
    }
}
