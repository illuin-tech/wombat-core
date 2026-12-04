package tech.illuin.wombat.core.source.persistence.micrometer.mapped;

import io.micrometer.core.instrument.Tag;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.MappedMicrometerMetricPersister.Value;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

public class KubernetesMapper implements MappedMicrometerMetricPersister.Mapper
{
    @Override
    public List<Tag> mapTags(AssetIdentity identity, AssetType type, MetricData data)
    {
        KubernetesData k8sData = asKubernetesData(data);

        return List.of(
            Tag.of(TAG_ENVIRONMENT, identity.environmentId()),
            Tag.of(TAG_ASSET, identity.id()),
            Tag.of(TAG_ASSET_TYPE, type.name()),
            Tag.of(TAG_SERVICE, data.serviceId()),
            Tag.of(TAG_K8S_CLUSTER, k8sData.cluster()),
            Tag.of(TAG_K8S_NAMESPACE, k8sData.namespace()),
            Tag.of(TAG_K8S_POD, k8sData.pod()),
            Tag.of(TAG_K8S_CONTAINER, data.serviceId())
        );
    }

    @Override
    public List<Value> mapValues(MetricData data)
    {
        KubernetesData k8sData = asKubernetesData(data);

        List<Value> values = new ArrayList<>(List.of(
            new Value(METRIC_K8S_CPU, k8sData.cpuNanocores()),
            new Value(METRIC_K8S_RAM, k8sData.ramBytes())
        ));
        for (PowerDraw.Part part : k8sData.power().parts())
            values.add(new Value(METRIC_K8S_POWER, part.watts(), powerTags(part)));
        k8sData.spend().amounts().forEach((currency, amount) -> values.add(
            new Value(METRIC_K8S_SPEND, amount, List.of(Tag.of(TAG_CURRENCY, currency.getCurrencyCode())))
        ));
        return values;
    }

    /* "CPU+MEMORY": the components in declaration order, which a part keeps them in */
    private static List<Tag> powerTags(PowerDraw.Part part)
    {
        return List.of(
            Tag.of(TAG_POWER_COVERS, part.covers().stream().map(Enum::name).collect(Collectors.joining("+"))),
            Tag.of(TAG_POWER_STATE, part.state().name())
        );
    }

    private static KubernetesData asKubernetesData(MetricData data)
    {
        if (data instanceof KubernetesData k8sData)
            return k8sData;
        throw new IllegalArgumentException("Data must be of type KubernetesData instead of provided " + data.getClass().getSimpleName());
    }
}
