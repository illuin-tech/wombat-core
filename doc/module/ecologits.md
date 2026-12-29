# Ecologits Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.ecologits`                          |
| **Kind**           | Family module                                                  |
| **Family**         | `LLM`                                                          |
| **Java Class**     | `tech.illuin.wombat.module.ecologits.EcologitsModule`          |
| **Components**     | `impact-resolver` (`EcologitsEvaluationResolver`), `referential`              |
| **Vocabulary**     | `ecologits`: the providers and models the EcoLogits API takes, see [Vocabulary](#vocabulary) |

## Description

The **Ecologits Module** estimates the multi-criteria environmental footprint of LLM inferences using the [EcoLogits](https://ecologits.ai/) API.

It defines no asset-type: it can serve every asset of the `LLM` family whose profile is an LLM profile (`LLMProfile`), unless the asset's own module brings an impact-resolver that accepts it.

Each service's model, a [term](../type-glossary.md#term), is resolved to a model EcoLogits lists, e.g. `anthropic:claude-sonnet-4-5` to `ecologits:claude-sonnet-4-5`. A few things to note:
- a model is estimated under the provider listing it, whoever serves it: an OpenRouter Llama is estimated under `huggingface_hub`. The service's own provider is not needed
- a model can be approximated by a variant, as long as it runs the same weights (a `snapshot`, `tier`, `offering` or `packaging`). A `quantized` copy is estimated under its own key instead, when EcoLogits lists it
- EcoLogits estimates an inference from its output tokens alone: input tokens do not change its impact

A service is left out of the asset's impact, with a warning on the impact, when:
- EcoLogits does not list its model, or has no estimation for it
- its source measures no output tokens, e.g. for an embedding model

The models EcoLogits lists are kept by the host's term resolver. Note that `TermResolver.DIRECT` holds nothing, so every service is left out if you use it.

## Vocabulary

The referential lists the providers EcoLogits takes, named, and the models the API lists for each of them. A model's metadata:

| Key | Type | Value |
|---|---|---|
| `provider` | `term` | the provider whose list holds the model, which EcoLogits estimates it under, e.g. `ecologits:huggingface_hub` |
| `huggingface-id` | `term` | for a model of `huggingface_hub`, its Hugging Face repository, its key, e.g. `hf:meta-llama/Meta-Llama-3.1-8B-Instruct` |
| `architecture` | `text` | `dense` or `moe` (mixture of experts) |
| `parameters` | `numeric` or `numeric-range` | the total parameters, a count |
| `active-parameters` | `numeric` or `numeric-range` | for `moe`, the parameters active per token, a count |
| `warnings` | `items` of `text` | what EcoLogits warns about its figures for the model, e.g. that its architecture has not been released |

## Settings

The module calls the public EcoLogits API unless given settings (`EcologitsSettings`), e.g. to reach a self-hosted instance.

```yaml
uri: "https://api.ecologits.ai/" # required - Base URI of the Ecologits API.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
default-location: "EEE" # optional (default: `XXX`, the world average) - Location assumed for the services located in the world.
```

A service's electricity mix is the one of its location: a service located in the world (`XXX`) gets the `default-location` instead, with a warning, and is sent as EcoLogits' world mix (`WOR`) when that is the world too. Europe (`EEE`) is a location too, sent as EcoLogits' European mix.
