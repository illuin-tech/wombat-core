package tech.illuin.wombat.core.activity.kubernetes;

import com.fasterxml.jackson.annotation.JsonInclude;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ClusterInfo;

import java.util.Map;
import java.util.Set;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;

/**
 * @param power the power measured for the asset's containers over the range, summed; {@link PowerDraw#NONE} when none
 *              was, which leaves the power to the impact methodology's model. {@code containerShares} split it as they
 *              split the CPU usage.
 */
public record KubernetesActivityData(
    ActivityRegime regime,
    Set<String> serviceIds,
    TimeRange range,
    CPUUsage cpuUsage,
    Map<String, Double> containerShares,
    Map<String, ClusterInfo> containerLocations,
    @JsonInclude(NON_EMPTY) PowerDraw power
) implements ActivityData
{
    public KubernetesActivityData
    {
        power = power != null ? power : PowerDraw.NONE;
    }

    /**
     * An activity with no measured power.
     */
    public KubernetesActivityData(
        ActivityRegime regime,
        Set<String> serviceIds,
        TimeRange range,
        CPUUsage cpuUsage,
        Map<String, Double> containerShares,
        Map<String, ClusterInfo> containerLocations
    ) {
        this(regime, serviceIds, range, cpuUsage, containerShares, containerLocations, PowerDraw.NONE);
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
