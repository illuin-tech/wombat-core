package tech.illuin.wombat.core.evaluation.impact.kubernetes;

import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.util.*;

public interface KubernetesMetricResolver
{
    Map<Long, Double> averageCpuPerBucket(TimeRange range, List<String> assetIds);

    Map<Long, Map<String, Double>> containerSharesPerBucket(TimeRange range, List<String> assetIds);

    Map<String, List<ContainerLocation>> containerLocations(TimeRange range, List<String> assetIds);

    /**
     * @return the power measured for the assets' containers, summed, averaged per bucket; no entry for the buckets
     *         where none was measured, e.g. for assets whose source measures no power
     */
    Map<Long, PowerDraw> averagePowerPerBucket(TimeRange range, List<String> assetIds);

    /**
     * @return what each of the assets' containers cost, as their sources report it, summed per bucket and container;
     *         no entry for the buckets or containers where none was reported
     */
    Map<Long, Map<String, Money>> spendPerBucket(TimeRange range, List<String> assetIds);
}
