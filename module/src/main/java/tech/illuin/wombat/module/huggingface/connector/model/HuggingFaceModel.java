package tech.illuin.wombat.module.huggingface.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * A model repository of the Hugging Face Hub, with only the fields the module reads.
 *
 * @param id          the repository id, {@code author/name}, e.g. {@code Qwen/Qwen3-32B}
 * @param pipelineTag the task the repository declares, e.g. {@code text-generation}; {@code null} when it declares none
 * @param safetensors its weights in safetensors files, {@code null} when it has none
 * @param gguf        its weights in GGUF files, {@code null} when it has none
 * @param config      what the Hub reads of its {@code config.json}, {@code null} when it has none
 * @param baseModels  the models it derives from, {@code null} when it declares none
 */
public record HuggingFaceModel(
    String id,
    @JsonProperty("pipeline_tag") String pipelineTag,
    Weights safetensors,
    Weights gguf,
    Config config,
    BaseModels baseModels
) {
    /**
     * @param total the parameters, a count
     */
    public record Weights(Long total) {}

    /**
     * A few keys of {@code config.json}: the Hub drops most of them.
     *
     * @param numExperts         for a mixture of experts, its experts
     * @param numExpertsPerTok   for a mixture of experts, the experts active per token
     * @param quantizationConfig for quantized weights, how they were quantized
     */
    public record Config(
        @JsonProperty("num_experts") Integer numExperts,
        @JsonProperty("num_experts_per_tok") Integer numExpertsPerTok,
        @JsonProperty("quantization_config") Quantization quantizationConfig
    ) {}

    /**
     * @param quantMethod e.g. {@code awq}, {@code gptq}, {@code fp8}
     */
    public record Quantization(@JsonProperty("quant_method") String quantMethod) {}

    /**
     * @param relation how it derives from them: {@code quantized}, {@code finetune}, {@code adapter} or {@code merge}
     */
    public record BaseModels(
        String relation,
        List<Ref> models
    ) {}

    public record Ref(String id) {}
}
