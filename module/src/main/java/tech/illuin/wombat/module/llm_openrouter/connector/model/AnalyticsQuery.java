package tech.illuin.wombat.module.llm_openrouter.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * A query of OpenRouter's analytics; empty filters are left out of the body.
 *
 * @param granularity {@code hour} or {@code day}, the width of the buckets the rows are grouped by
 */
public record AnalyticsQuery(
    @JsonProperty("metrics") List<String> metrics,
    @JsonProperty("dimensions") List<String> dimensions,
    @JsonProperty("filters") List<Filter> filters,
    @JsonProperty("time_range") TimeRange timeRange,
    @JsonProperty("granularity") String granularity,
    @JsonProperty("limit") int limit
) {
    /**
     * @param start ISO 8601 UTC, to the second
     * @param end   ISO 8601 UTC, to the second
     */
    public record TimeRange(
        @JsonProperty("start") String start,
        @JsonProperty("end") String end
    ) {}

    /**
     * @param operator {@code in} for a set of values
     */
    public record Filter(
        @JsonProperty("field") String field,
        @JsonProperty("operator") String operator,
        @JsonProperty("value") List<String> value
    ) {
        public static Filter in(String field, List<String> values)
        {
            return new Filter(field, "in", values);
        }
    }
}
