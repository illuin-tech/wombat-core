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

EcoLogits is sent the key of each service's provider and model, which are [terms](../type-glossary.md#term): `anthropic:claude-sonnet-4-5` is sent as `claude-sonnet-4-5`. A provider EcoLogits does not know, or a model it has no estimation for, leaves its service out of the asset's impact, with a warning on the impact. EcoLogits estimates an inference from its output tokens alone: a service whose source measures no output tokens is left out too, and input tokens do not change its impact.

## Vocabulary

The referential lists the providers EcoLogits takes, named, and the models the API lists for each of them. A model's metadata:

| Key | Type | Value |
|---|---|---|
| `architecture` | `text` | `dense` or `moe` (mixture of experts) |
| `parameters` | `numeric` or `numeric-range` | the total parameters, a count |
| `active-parameters` | `numeric` or `numeric-range` | for `moe`, the parameters active per token, a count |
| `warnings` | `items` of `text` | what EcoLogits warns about its figures for the model, e.g. that its architecture has not been released |

## Settings

The module calls the public EcoLogits API unless given settings (`EcologitsSettings`), e.g. to reach a self-hosted instance.

```yaml
uri: "https://api.ecologits.ai/" # required - Base URI of the Ecologits API.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```
