package tech.illuin.wombat.core.activity.kubernetes;

import com.fasterxml.jackson.annotation.JsonInclude;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ClusterInfo;

import java.util.Map;
import java.util.Set;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;

/**
 * @param power the power measured for the asset's containers over the range, summed; {@link PowerDraw#NONE} when none
 *              was, which leaves the power to the impact methodology's model. {@code containerShares} split it as they
 *              split the CPU usage.
 * @param spend what each container cost over the range, by the container's key in {@code containerShares}, as its
 *              source reports it; empty when none reports any
 */
public record KubernetesActivityData(
    ActivityRegime regime,
    Set<String> serviceIds,
    TimeRange range,
    CPUUsage cpuUsage,
    Map<String, Double> containerShares,
    Map<String, ClusterInfo> containerLocations,
    @JsonInclude(NON_EMPTY) PowerDraw power,
    @JsonInclude(NON_EMPTY) Map<String, Money> spend
) implements ActivityData
{
    public KubernetesActivityData
    {
        power = power != null ? power : PowerDraw.NONE;
        spend = spend != null ? Map.copyOf(spend) : Map.of();
    }

    /**
     * An activity with no measured power nor spend.
     */
    public KubernetesActivityData(
        ActivityRegime regime,
        Set<String> serviceIds,
        TimeRange range,
        CPUUsage cpuUsage,
        Map<String, Double> containerShares,
        Map<String, ClusterInfo> containerLocations
    ) {
        this(regime, serviceIds, range, cpuUsage, containerShares, containerLocations, PowerDraw.NONE, Map.of());
    }

    public KubernetesActivityData(
        ActivityRegime regime,
        Set<String> serviceIds,
        TimeRange range,
        double cpuUsage,
        Map<String, Double> containerShares,
        Map<String, ClusterInfo> containerLocations
    ) {
        this(regime, serviceIds, range, CPUUsage.nanocores(cpuUsage), containerShares, containerLocations);
    }

    @Override
    public ServiceFamily family()
    {
        return ServiceFamily.KUBERNETES_CONTAINER;
    }
}
