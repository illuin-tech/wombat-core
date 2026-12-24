package tech.illuin.wombat.module.llm_openai.connector.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenAIUsageReport(
    @JsonProperty("data") List<Bucket> data,
    @JsonProperty("has_more") boolean hasMore,
    @JsonProperty("next_page") String nextPage
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Bucket(
        @JsonProperty("start_time") long startTime,
        @JsonProperty("end_time") long endTime,
        @JsonProperty("results") List<Result> results
    ) {}

    /**
     * @param inputCachedTokens null when not reported, e.g. for embeddings
     * @param outputTokens      null for embeddings, which generate none
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(
        @JsonProperty("model") String model,
        @JsonProperty("input_tokens") long inputTokens,
        @JsonProperty("input_cached_tokens") Long inputCachedTokens,
        @JsonProperty("output_tokens") Long outputTokens,
        @JsonProperty("num_model_requests") long modelRequests
    ) {}
}
