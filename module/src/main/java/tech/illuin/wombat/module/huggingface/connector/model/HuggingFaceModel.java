package tech.illuin.wombat.module.huggingface.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A model repository of the Hugging Face Hub, with only the fields the module reads.
 *
 * @param id          the repository id, {@code author/name}, e.g. {@code Qwen/Qwen3-32B}
 * @param pipelineTag the task the repository declares, e.g. {@code text-generation}; {@code null} when it declares none
 */
public record HuggingFaceModel(
    String id,
    @JsonProperty("pipeline_tag") String pipelineTag
) {}
