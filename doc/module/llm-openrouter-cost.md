# LLM OpenRouter Cost Module

| Property           | Value                                                                  |
|--------------------|------------------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.llm-openrouter-cost`                        |
| **Kind**           | Family module                                                          |
| **Family**         | `LLM`                                                                  |
| **Java Class**     | `tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterCostModule`     |
| **Components**     | `cost-resolver` (`LLMOpenRouterCostResolver`)                          |

## Description

The **LLM OpenRouter Cost Module** prices LLM services:
- at the spend their activity carries, when their source reports one
- otherwise from their tokens, at the prices of the [OpenRouter catalog](https://openrouter.ai/models)

It defines no asset-type: it can serve every asset of the `LLM` family whose profile is an LLM profile (`LLMProfile`), unless the asset's own module brings a cost-resolver that accepts it.

### From tokens to a cost

For a service with no spend, the cost is an estimate at list prices, in the currency of its model's prices:
- its uncached input tokens at the model's input price
- its cached input tokens at the model's cached input price, or at its input price when the vocabulary gives none
- its output tokens at the model's output price

### Finding a model's prices

Each service's model, a [term](../type-glossary.md#term), is resolved into the `openrouter` vocabulary of the [LLM OpenRouter module](llm-openrouter.md), whose referential lists the models of the catalog with their prices (e.g. `openrouter:anthropic/claude-4.5-sonnet-20250929`).

A model is priced when:
- it is in that vocabulary, or translated into it
- it is approximated by a snapshot of it, since a dated id names the same model (e.g. `claude-sonnet-4-5` is priced as `anthropic/claude-4.5-sonnet-20250929`)

Otherwise, its service is left out of the cost and named in the cost's warnings. This happens when:
- nothing names the model in that vocabulary
- it is only guessed, from a term listed under its key
- it is approximated in any other way, e.g. by a provider's offering, which is priced otherwise
- it has no fixed price, such as a router
- it is a variant (`:batch`, `:free`) the vocabulary does not list. A variant is priced at its own price, never as the model itself

Note that prices come from the host's term resolver, and that it is up to the host to list the referentials and keep them. They are the catalog's as last listed: a past range is priced at today's prices.

## Settings

The module has no settings: it calls no system, and reads its prices from the host's term resolver.
