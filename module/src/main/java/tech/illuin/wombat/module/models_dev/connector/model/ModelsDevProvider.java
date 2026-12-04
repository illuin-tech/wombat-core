package tech.illuin.wombat.module.models_dev.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * A provider of the models.dev catalog, i.e. who serves the models (a lab, a cloud, a gateway), with only the fields
 * the module reads.
 *
 * @param models the models it serves, by its own model id
 */
public record ModelsDevProvider(
    Map<String, Model> models
) {
    public ModelsDevProvider
    {
        models = models == null ? Map.of() : models;
    }

    /**
     * @param canonicalModelId the model whoever serves it, as {@code lab/model}, e.g. {@code anthropic/claude-opus-4-5}
     *                         for both Anthropic's {@code claude-opus-4-5} and Bedrock's
     *                         {@code us.anthropic.claude-opus-4-5}; {@code null} for the entries the catalog has not
     *                         linked to one
     */
    public record Model(
        @JsonProperty("canonical_model_id") String canonicalModelId
    ) {}
}
