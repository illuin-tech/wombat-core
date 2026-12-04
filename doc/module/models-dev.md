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

The catalog lists each model under every provider serving it, by that provider's own id, and links most of them to a canonical id, `lab/model`. The module lists those canonical ids only, with their labs as providers: `modelsdev:anthropic/claude-opus-4-5` is Anthropic's `claude-opus-4-5` as much as Bedrock's `us.anthropic.claude-opus-4-5`. An entry the catalog has not linked to a canonical id is left out.

The other modules take a `modelsdev` term as they take any [term](../type-glossary.md#term) of a vocabulary they don't speak: Ecologits is sent its key, `anthropic/claude-opus-4-5`, which it does not know.

## Settings

The module reads the public catalog unless given settings (`ModelsDevSettings`), e.g. to reach a mirror.

```yaml
uri: "https://models.dev/" # required - Base URI of the models.dev catalog.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```
