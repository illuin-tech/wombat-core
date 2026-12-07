# Hugging Face Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.huggingface`                        |
| **Kind**           | Family module                                                  |
| **Family**         | `LLM`                                                          |
| **Java Class**     | `tech.illuin.wombat.module.huggingface.HuggingFaceModule`      |
| **Components**     | `referential`                                                  |
| **Vocabulary**     | `hf`: the repository ids of the Hugging Face Hub; lists the language models of the configured authors |

## Description

The **Hugging Face Module** lists the language models some authors publish on the [Hugging Face Hub](https://huggingface.co), for users to pick from when they name an open-weight LLM, e.g. one they serve with vLLM. It provides no other component: it neither sources nor evaluates any asset.

A model is named by its repository id, `hf:Qwen/Qwen3-32B`. The Hub holds millions of models, so the module lists those of a few authors only: by default the main open-weight labs. It lists each author's 1,000 most downloaded models whose task is text generation or image-text-to-text, or which declare no task. Any other repository id is still a valid `hf` term, only not suggested.

Ecologits names its `huggingface_hub` models by repository id, so an `hf` model is sent to it under its own name: with the provider `huggingface_hub`, `hf:mistralai/Mistral-7B-Instruct-v0.3` is a model Ecologits estimates. A repository renamed since Ecologits listed it is not: `hf:meta-llama/Llama-3.1-8B-Instruct` is Ecologits' `meta-llama/Meta-Llama-3.1-8B-Instruct`.

## Vocabulary

The referential lists each author's models, by repository id, with what the Hub reads of their weights and config. A model's metadata, each key left out when the Hub doesn't say:

| Key | Type | Value |
|---|---|---|
| `open-weights` | `flag` | always `true`: a repository publishes its weights |
| `parameters` | `numeric` | the total parameters, a count, from its safetensors or GGUF weights |
| `architecture` | `text` | `moe` (mixture of experts) when its config names experts. Never `dense`: the Hub drops the experts of a multimodal MoE's config, e.g. Llama 4 Scout's |
| `quantization` | `text` | how its weights were quantized, e.g. `awq`, `gptq`, `fp8`, `mxfp4`, or `gguf` for GGUF weights |
| `base-model` | `term`, or `items` of `term` for a merge | the models it derives from, e.g. `hf:Qwen/Qwen3-14B` for `hf:Qwen/Qwen3-14B-AWQ` |
| `base-model-relation` | `text` | how it derives from them: `quantized`, `finetune`, `adapter` or `merge` |

## Settings

The module reads the public Hub and lists the default authors unless given settings (`HuggingFaceSettings`).

```yaml
uri: "https://huggingface.co/" # required - Base URI of the Hugging Face Hub.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
authors: # optional - Users or organizations whose models are listed, the main open-weight labs by default.
  - "mistralai"
  - "Qwen"
```
