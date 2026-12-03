package tech.illuin.wombat.module.llm_openrouter.connector.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ModelsResponse(
    @JsonProperty("data") List<Model> data
) {
    /**
     * @param id            the name users see, e.g. {@code openai/gpt-6.2-astra:batch}, a variant after its {@code :}
     * @param canonicalSlug the permaslug, the model itself, which analytics filters and rows use; shared by a model's
     *                      variants, e.g. {@code openai/gpt-6.2-astra-20261117}
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Model(
        @JsonProperty("id") String id,
        @JsonProperty("canonical_slug") String canonicalSlug,
        @JsonProperty("name") String name,
        @JsonProperty("hugging_face_id") String huggingFaceId,
        @JsonProperty("context_length") Long contextLength,
        @JsonProperty("pricing") Pricing pricing
    ) {}

    /**
     * In USD per token, served as strings; {@code -1} when the price varies, e.g. for a router.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Pricing(
        @JsonProperty("prompt") BigDecimal prompt,
        @JsonProperty("input_cache_read") BigDecimal inputCacheRead,
        @JsonProperty("completion") BigDecimal completion
    ) {}
}
