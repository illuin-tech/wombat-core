# OpenModels Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.openmodels`                         |
| **Kind**           | Family module                                                  |
| **Family**         | `LLM`                                                          |
| **Java Class**     | `tech.illuin.wombat.module.openmodels.OpenModelsModule`        |
| **Components**     | `referential`                                                  |
| **Vocabulary**     | `openmodels`: the model and provider ids of the [OpenModels](https://openmodels.run) registry; lists its providers, then its models |

## Description

The **OpenModels Module** lists the models and inference providers of the [OpenModels](https://openmodels.run) registry as [terms](../type-glossary.md#term), which the host suggests where an asset names a provider or a model. It serves no asset: it has a referential only.

- A model is a registry id, with dots written as hyphens: `openmodels:claude-sonnet-4-5`, `openmodels:gpt-5-4-mini`.
- A provider is whoever serves models through an API, the model's own developer included: `openmodels:anthropic`, `openmodels:together-ai`, `openmodels:amazon-bedrock`.

No component speaks this vocabulary: a component calling another system with an `openmodels` term guesses the same key in its own vocabulary, e.g. EcoLogits is sent `claude-sonnet-4-5`.

## Settings

The module calls the public OpenModels API unless given settings (`OpenModelsSettings`), e.g. to go through a proxy.

```yaml
uri: "https://api.openmodels.run/" # required - Base URI of the OpenModels API.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```
