# OpenModels Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.openmodels`                         |
| **Kind**           | Family module                                                  |
| **Family**         | `LLM`                                                          |
| **Java Class**     | `tech.illuin.wombat.module.openmodels.OpenModelsModule`        |
| **Components**     | `referential`                                                  |
| **Vocabulary**     | `openmodels`: the providers, models, and models as each provider serves them of the [OpenModels](https://openmodels.run) registry, see [Vocabulary](#vocabulary) |

## Description

The **OpenModels Module** lists the inference providers and models of the [OpenModels](https://openmodels.run) registry as [terms](../type-glossary.md#term), for users to pick from when an asset names a provider or a model. It provides no other component: it neither sources nor evaluates any asset.

No other module speaks this vocabulary, so it is up to the host's term resolver to find their equivalent. For instance, `openmodels:claude-sonnet-4-5` can be matched with Ecologits' `claude-sonnet-4-5`, since Ecologits lists a model under the same key.

## Vocabulary

- **A provider** is whoever serves models through an API, the models' developer included, e.g. `openmodels:anthropic`, `openmodels:together-ai`, `openmodels:amazon-bedrock`. It is named, with no metadata.
- **A model it serves** is keyed by the registry's path for that pair, `provider/model`, e.g. `openmodels:together-ai/deepseek-v3`. Each provider is followed by the models it serves, which are named after the model.
- **A model** is a registry id, with dots written as hyphens, e.g. `openmodels:claude-sonnet-4-5`, `openmodels:gpt-5-4-mini`. Models are named, and listed after every provider.

A provider sets its own prices, so prices belong to a model as one provider serves it, never to the model itself.

The metadata of a model:

| Key | Type | Value |
|---|---|---|
| `context-length` | `numeric` | the context window, a count of tokens |
| `parameters`, `active-parameters` | `numeric` | its parameters, and those active per token, each a count; only when the registry gives them |

The metadata of a model as a provider serves it:

| Key | Type | Value |
|---|---|---|
| `base-model` | `term` | the model |
| `base-model-relation` | `text` | `offering` |
| `provider-id` | `term` | the provider |
| `provider-model-id` | `text` | the id the provider's API takes for it, e.g. `claude-sonnet-4-5-20251001` or `deepseek-ai/DeepSeek-V3` |
| `context-length` | `numeric` | the context window, a count of tokens, when the provider's differs from the model's |
| `input-price`, `cached-input-price`, `output-price` | `price` | per million tokens, in the currency the registry gives; each left out when the registry does not know it |

## Settings

The module calls the public OpenModels API unless given settings (`OpenModelsSettings`), e.g. to go through a proxy.

```yaml
uri: "https://api.openmodels.run/" # required - Base URI of the OpenModels API.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```
