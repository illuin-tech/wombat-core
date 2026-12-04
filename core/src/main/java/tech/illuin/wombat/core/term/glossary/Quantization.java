package tech.illuin.wombat.core.term.glossary;

/**
 * How a model's weights are quantized, by the {@code quant_method} of its config on the Hugging Face Hub: every method
 * of transformers' {@code QuantizationMethod}, and the formats the Hub's configs name besides, NVIDIA ModelOpt's and
 * ExLlama's.
 */
public enum Quantization implements Choice
{
    AQLM("aqlm", "Additive quantization of language models"),
    AUTO_ROUND("auto-round", "Intel's AutoRound"),
    AWQ("awq", "Activation-aware weight quantization"),
    BITNET("bitnet", "BitNet ternary weights"),
    BITSANDBYTES("bitsandbytes", "bitsandbytes 4- or 8-bit weights"),
    COMPRESSED_TENSORS("compressed-tensors", "The compressed-tensors format of llm-compressor"),
    EETQ("eetq", "EETQ 8-bit integer weights"),
    EXL2("exl2", "ExLlamaV2 weights"),
    EXL3("exl3", "ExLlamaV3 weights"),
    FBGEMM_FP8("fbgemm_fp8", "FBGEMM 8-bit floating point weights"),
    FOUR_OVER_SIX("fouroversix", "Four Over Six, an NVFP4 variant scaling each block to 4 or 6"),
    FP8("fp8", "8-bit floating point weights"),
    FP_QUANT("fp_quant", "FP-Quant 4-bit floating point weights"),
    GEMMA("gemma", "Gemma's own pre-quantized checkpoints"),
    GGUF("gguf", "GGUF weights, for llama.cpp"),
    GPTQ("gptq", "GPTQ post-training quantization"),
    HIGGS("higgs", "HIGGS 2- to 4-bit weights"),
    HQQ("hqq", "Half-quadratic quantization"),
    METAL("metal", "Metal affine quantization, for Apple Silicon"),
    MODELOPT("modelopt", "NVIDIA ModelOpt weights"),
    MXFP4("mxfp4", "4-bit microscaling floating point weights"),
    MXFP8("mxfp8", "8-bit microscaling floating point weights"),
    NVFP4("nvfp4", "NVIDIA 4-bit floating point weights"),
    QUANTO("quanto", "Optimum Quanto weights"),
    QUARK("quark", "AMD Quark weights"),
    SINQ("sinq", "Sinkhorn-normalized quantization"),
    SPQR("spqr", "Sparse-quantized representation"),
    TORCHAO("torchao", "PyTorch torchao weights"),
    VPTQ("vptq", "Vector post-training quantization"),
    ;

    private final String key;
    private final String description;

    Quantization(String key, String description)
    {
        this.key = key;
        this.description = description;
    }

    @Override
    public String key()
    {
        return key;
    }

    @Override
    public String description()
    {
        return description;
    }
}
