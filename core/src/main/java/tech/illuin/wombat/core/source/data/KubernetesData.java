package tech.illuin.wombat.core.source.data;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.util.Objects;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;

/**
 * @param power the electric power measured for the container over the sampled window; {@link PowerDraw#NONE} when its
 *              source measures none, which leaves the power to the impact methodology's model
 * @param spend  what the container cost over the sampled window, as its source reports it; {@link Money#NONE} when it
 *               reports none
 */
@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.PROPERTY,
    property = "family",
    defaultImpl = KubernetesData.class
)
public record KubernetesData(
    String serviceId,
    String cluster,
    String namespace,
    String pod,
    double cpuNanocores,
    double ramBytes,
    @JsonInclude(NON_EMPTY) PowerDraw power,
    @JsonInclude(NON_EMPTY) Money spend
) implements MetricData {
    public KubernetesData {
        serviceId = Objects.requireNonNull(serviceId);
        cluster = Objects.requireNonNull(cluster);
        namespace = Objects.requireNonNull(namespace);
        pod = Objects.requireNonNull(pod);
        power = power != null ? power : PowerDraw.NONE;
        spend = spend != null ? spend : Money.NONE;
    }

    /**
     * A sample with no measured power nor spend.
     */
    public KubernetesData(String serviceId, String cluster, String namespace, String pod, double cpuNanocores, double ramBytes)
    {
        this(serviceId, cluster, namespace, pod, cpuNanocores, ramBytes, PowerDraw.NONE, Money.NONE);
    }

    @Override
    public ServiceFamily serviceFamily()
    {
        return ServiceFamily.KUBERNETES_CONTAINER;
    }
}
