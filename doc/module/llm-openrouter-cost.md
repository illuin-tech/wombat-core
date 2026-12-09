# LLM OpenRouter Cost Module

| Property           | Value                                                                  |
|--------------------|------------------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.llm-openrouter-cost`                        |
| **Kind**           | Family module                                                          |
| **Family**         | `LLM`                                                                  |
| **Java Class**     | `tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterCostModule`     |
| **Components**     | `cost-resolver` (`LLMOpenRouterCostResolver`)                          |

## Description

The **LLM OpenRouter Cost Module** prices LLM services at the spend their activity carries, as their source reports it, and the others' tokens at the prices of the [OpenRouter catalog](https://openrouter.ai/models).

It defines no asset-type: it can serve every asset of the `LLM` family whose profile is an LLM profile (`LLMProfile`), unless the asset's own module brings a cost-resolver that accepts it.

Each service's model, a [term](../type-glossary.md#term), is resolved into the `openrouter` vocabulary of the [LLM OpenRouter module](llm-openrouter.md), whose referential lists the models of the OpenRouter catalog with their prices (e.g. `openrouter:anthropic/claude-4.5-sonnet-20250929`). The prices are read from the entry the host's term resolver gives with the resolution, the host deciding how the referentials are listed and kept. A model is priced when it is in that vocabulary or translated into it, or approximated by a snapshot of it, since a dated id names the same model (e.g. `claude-sonnet-4-5` priced as `anthropic/claude-4.5-sonnet-20250929`). It is left out when nothing names it in that vocabulary, when it is only guessed from a term listed under its key, or when it is approximated across any other relation, e.g. a provider's offering, which is priced otherwise. A service left out of the cost, for this or any reason below, is named in the cost's warnings.

A service with a spend costs that spend. Any other costs, in the currency of its model's prices:
- its uncached input tokens at the model's input price;
- its cached input tokens at the model's cached input price, or at its input price when the vocabulary gives none;
- its output tokens at the model's output price.

The prices are the catalog's as the host last listed it: a past range is priced at today's prices. A model with no fixed price, such as a router, is not priced. A variant of a model (`:batch`, `:free`) is priced at its own price, never as the model itself: a variant the vocabulary does not list is not priced. For a service with no spend, the cost is an estimate at list prices.

## Settings

The module has no settings: it calls no system, and reads its prices from the host's term resolver.
