package tech.illuin.wombat.module.models_dev.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * A provider of the models.dev catalog, i.e. who serves the models (a lab, a cloud, a gateway), with only the fields
 * the module reads.
 *
 * @param name   its name to show, e.g. {@code Anthropic}
 * @param models the models it serves, by its own model id
 */
public record ModelsDevProvider(
    String name,
    Map<String, Model> models
) {
    public ModelsDevProvider
    {
        models = models == null ? Map.of() : models;
    }

    /**
     * A model as one provider serves it: its name, limits and prices are that provider's.
     *
     * @param releaseDate      {@code yyyy-MM-dd}, or {@code yyyy-MM} when the catalog knows no better
     * @param canonicalModelId the model whoever serves it, as {@code lab/model}, e.g. {@code anthropic/claude-opus-4-5}
     *                         for both Anthropic's {@code claude-opus-4-5} and Bedrock's
     *                         {@code us.anthropic.claude-opus-4-5}; {@code null} for the entries the catalog has not
     *                         linked to one
     */
    public record Model(
        String name,
        String family,
        @JsonProperty("release_date") String releaseDate,
        @JsonProperty("open_weights") Boolean openWeights,
        Boolean reasoning,
        Modalities modalities,
        Limit limit,
        Cost cost,
        @JsonProperty("canonical_model_id") String canonicalModelId
    ) {
        public Model
        {
            modalities = modalities == null ? new Modalities(null, null) : modalities;
            limit = limit == null ? new Limit(null, null) : limit;
            cost = cost == null ? new Cost(null, null, null, null) : cost;
        }
    }

    /**
     * @param input  e.g. {@code text}, {@code image}, {@code pdf}, {@code audio}, {@code video}
     * @param output the same kinds
     */
    public record Modalities(
        List<String> input,
        List<String> output
    ) {}

    /**
     * @param context the context window, in tokens
     * @param output  the most tokens one response may hold
     */
    public record Limit(
        Long context,
        Long output
    ) {}

    /**
     * In USD per million tokens, for the shortest context when the price varies with it.
     */
    public record Cost(
        Double input,
        Double output,
        @JsonProperty("cache_read") Double cacheRead,
        @JsonProperty("cache_write") Double cacheWrite
    ) {}
}
