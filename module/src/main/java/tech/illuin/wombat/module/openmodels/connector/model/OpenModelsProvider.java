package tech.illuin.wombat.module.openmodels.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * A provider with the models it serves: the registry's mappings, each with the provider's own id and prices for it.
 */
public record OpenModelsProvider(
    String name,
    List<Mapping> models
) {
    public record Mapping(
        @JsonProperty("model_id") String modelId,
        @JsonProperty("model_name") String modelName,
        @JsonProperty("provider_model_name") String providerModelName,
        @JsonProperty("context_window_override") Long contextWindowOverride,
        Pricing pricing
    ) {}

    /**
     * Per million tokens, in {@code currency}.
     */
    public record Pricing(
        String currency,
        @JsonProperty("input_per_million") Double inputPerMillion,
        @JsonProperty("cache_read_per_million") Double cacheReadPerMillion,
        @JsonProperty("output_per_million") Double outputPerMillion
    ) {}
}
