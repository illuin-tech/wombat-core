package tech.illuin.wombat.module.llm_openrouter.connector.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AnalyticsResponse(
    @JsonProperty("data") Result data
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(
        @JsonProperty("data") List<Row> data,
        @JsonProperty("metadata") Metadata metadata
    ) {}

    /**
     * One bucket of one model. Counts may be served as strings, which Jackson reads as numbers.
     *
     * @param bucket  the bucket's start, keyed by the granularity and by the data the query was served from
     * @param model   the permaslug
     * @param variant    e.g. {@code batch}, none for the model itself
     * @param totalUsage what the bucket's traffic cost, in USD, credits and BYOK alike; null when not served
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Row(
        @JsonProperty("date__hour") @JsonAlias({ "date__day", "created_at__hour", "created_at__day" }) String bucket,
        @JsonProperty("model") String model,
        @JsonProperty("variant") String variant,
        @JsonProperty("tokens_prompt") long tokensPrompt,
        @JsonProperty("cached_tokens") long cachedTokens,
        @JsonProperty("tokens_completion") long tokensCompletion,
        @JsonProperty("request_count") long requestCount,
        @JsonProperty("total_usage") BigDecimal totalUsage
    ) {}

    /**
     * @param truncated whether the query's {@code limit} left rows out
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Metadata(
        @JsonProperty("truncated") boolean truncated
    ) {}
}
