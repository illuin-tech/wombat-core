# models.dev Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.models-dev`                         |
| **Kind**           | Family module                                                  |
| **Family**         | `LLM`                                                          |
| **Java Class**     | `tech.illuin.wombat.module.models_dev.ModelsDevModule`         |
| **Components**     | `referential`                                                  |
| **Vocabulary**     | `modelsdev`: the labs and canonical model ids of the models.dev catalog; lists every lab, and the models the catalog links to it |

## Description

The **models.dev Module** lists the models of the open [models.dev](https://models.dev) catalog, for users to pick from when they name an LLM. It provides no other component: it neither sources nor evaluates any asset.

You can use a `modelsdev` term like any other [term](../type-glossary.md#term), but the other modules don't speak this vocabulary: it is up to the host's term resolver to find their equivalent. For instance, Ecologits leaves `modelsdev:anthropic/claude-opus-4-5` out of the impact if it isn't linked to a model it lists.

## Vocabulary

The catalog lists each model under every provider serving it, by that provider's own id, and links most of them to a canonical id, `lab/model`.

The referential only lists those canonical ids, each after its lab. For instance, `modelsdev:anthropic/claude-opus-4-5` stands for Anthropic's `claude-opus-4-5` as much as for Bedrock's `us.anthropic.claude-opus-4-5`.
An entry the catalog has not linked to a canonical id is left out.

A lab is named as the catalog names it, when it serves models itself.
As for models, their name and figures vary with who serves them: the referential takes the lab's own when it serves the model, and otherwise those most providers give.

A model's metadata:

| Key | Type | Value |
|---|---|---|
| `provider-id` | `term` | the lab, when it serves the model: its prices are those given, e.g. `modelsdev:anthropic` |
| `provider-model-id` | `text` | the id the lab's API takes for it, e.g. `claude-opus-4-5` |
| `model-family` | `text` | the line of models it belongs to, e.g. `claude-opus` |
| `release-date` | `timestamp` | the start of its release day, or month when the catalog knows no better, in UTC |
| `open-weights` | `flag` | whether its weights are published |
| `reasoning` | `flag` | whether it reasons before answering, spending output tokens on it |
| `input-modalities`, `output-modalities` | `items` of `text` | what it reads and writes: `text`, `image`, `pdf`, `audio`, `video` |
| `context-length` | `numeric` | the context window, a count of tokens |
| `output-length` | `numeric` | the most tokens one response may hold, a count |
| `input-price`, `cached-input-price`, `cache-write-price`, `output-price` | `price` | per million tokens, in the currency models.dev quotes (USD), for the shortest context when it varies; the lab's own only, left out when the lab does not serve the model |

## Settings

The module reads the public catalog unless given settings (`ModelsDevSettings`), e.g. to reach a mirror.

```yaml
uri: "https://models.dev/" # required - Base URI of the models.dev catalog.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```
