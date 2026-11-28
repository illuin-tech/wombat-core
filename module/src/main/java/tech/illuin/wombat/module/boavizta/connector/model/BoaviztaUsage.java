package tech.illuin.wombat.module.boavizta.connector.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;

/**
 * @param timeWorkload  the load Boavizta models the power from, null when the power is measured
 * @param hoursLifeTime the hardware lifetime Boavizta allocates the embedded impacts over, {@code null} for its
 *                      default for the instance
 * @param avgPower      the measured average power in watts, which Boavizta uses instead of modelling it from
 *                      {@code timeWorkload}; null when unmeasured
 * @param useTimeRatio  the share of the duration the server is used, null for Boavizta's default for the instance
 */
public record BoaviztaUsage(
    @JsonProperty("usage_location") String usageLocation,
    @JsonProperty("time_workload") @JsonInclude(NON_NULL) List<LoadSegment> timeWorkload,
    @JsonProperty("hours_life_time") @JsonInclude(NON_NULL) Double hoursLifeTime,
    @JsonProperty("avg_power") @JsonInclude(NON_NULL) Double avgPower,
    @JsonProperty("use_time_ratio") @JsonInclude(NON_NULL) Double useTimeRatio
) {
    public BoaviztaUsage(String usageLocation, List<LoadSegment> timeWorkload, Double hoursLifeTime)
    {
        this(usageLocation, timeWorkload, hoursLifeTime, null, null);
    }

    public BoaviztaUsage(String usageLocation, List<LoadSegment> timeWorkload)
    {
        this(usageLocation, timeWorkload, null);
    }

    public record LoadSegment(
        @JsonProperty("time_percentage") double timePercentage,
        @JsonProperty("load_percentage") double loadPercentage
    ) {}
}
