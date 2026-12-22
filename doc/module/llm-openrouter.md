# LLM OpenRouter Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.llm-openrouter`                     |
| **Family**         | `LLM`                                                          |
| **Java Class**     | `tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule` |
| **Components**     | `activity-resolver` (`LLMOpenRouterActivityResolver`), `referential` |
| **Vocabulary**     | `openrouter`: the models of the OpenRouter catalog by permaslug and variant, and their authors, see [Vocabulary](#vocabulary) |

## Description

The **LLM OpenRouter Module** queries the [OpenRouter analytics](https://openrouter.ai/docs/api/api-reference/analytics/query-analytics-data) on demand to retrieve the tokens and requests per model over the evaluated time range.

Unlike source-based modules, it does not poll nor persist metrics in Wombat's metric store: traffic is fetched from OpenRouter whenever an evaluation or a timeline is requested, OpenRouter being the system of record.

Use this module when:
- Your organization routes its LLM traffic through OpenRouter and holds a management key.
- You want measured (rather than modeled) token volumes and request counts, whatever vendor or host serves the traffic.
- You need to scope the footprint to a subset of models, workspaces or API keys of your organization.

## Vocabulary

The referential lists the models of the OpenRouter catalog, named, each after its author. A model is listed by its permaslug, and each of its variants by the permaslug followed by the variant, e.g. `openrouter:openai/gpt-6.2-astra-20261117:batch` for `openai/gpt-6.2-astra:batch`, with its own name and prices. A model OpenRouter lists only as a variant, e.g. `:free`, is listed by that variant alone. A model's metadata:

| Key | Type | Value |
|---|---|---|
| `variant` | `text` | for a variant, its name, e.g. `batch` |
| `base-model` | `term` | for a variant, its model, when the catalog lists it |
| `base-model-relation` | `text` | `tier`, with `base-model` |
| `context-length` | `numeric` | the context window, a count of tokens |
| `huggingface-id` | `term` | the Hugging Face repository of its weights, e.g. `hf:Qwen/Qwen3-32B` |
| `input-price`, `cached-input-price`, `output-price` | `price` | per million tokens, in the currency OpenRouter quotes (USD); left out when it varies, e.g. a router's |
| `moving` | `flag` | an alias that points at another model over time (`~…`) |
| `router` | `flag` | a router that picks a model per request (`openrouter/…`) |

## Settings

The module calls the public OpenRouter API unless given settings (`LLMOpenRouterSettings`), e.g. to go through a proxy. An asset may set its own `api-url` and `proxy-url`, which take precedence.

```yaml
api-url: "https://openrouter.ai/api" # required - Base URL of the OpenRouter API.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```

## Configuration Specification

The module registers the asset type `tech.illuin.wombat-module.llm-openrouter` with a profile configuration (`LLMOpenRouterProfile`). Its settings are `LLMOpenRouterSettings`.

For cross-cutting data formats such as `Country`, refer to the [Generic Type Glossary](../type-glossary.md).

```yaml
id: "openrouter-org" # required - Unique identifier for the asset.
environment-id: "production" # required - Identifier of the environment (e.g. `production`, `staging`).
settings:
  management-key: "secrets.openrouter.management-key" # required - Secret resolver key for an OpenRouter management key; an inference key is rejected by the analytics endpoint. A read-only key is enough.
  api-url: "https://openrouter.ai/api" # optional (default: the module's settings) - Base URL of the OpenRouter API.
  proxy-url: "http://proxy.corp.internal:8080" # optional (default: the module's settings) - HTTP corporate proxy URL; must include a host and a port.
profile: # required - Analytics scope.
  location: "USA" # optional (default: USA) - ISO 3166-1 alpha-3 (or alpha-2) country code where inference is assumed to occur.
  models: # optional (default: all models) - Restricts the analytics to these models, as terms resolved into OpenRouter's permaslugs.
    - "openrouter:anthropic/claude-4.5-sonnet-20250929"
  workspace-ids: # optional (default: all workspaces) - Restricts the analytics to these workspace identifiers.
    - "prod"
  api-key-ids: # optional (default: all API keys) - Restricts the analytics to these API key identifiers; the management key then needs to see all API keys.
    - "a1b2c3"
```

### Behavior

- **Services**: each model reported by OpenRouter becomes a service of the asset, identified by its **permaslug** (e.g. `anthropic/claude-4.5-sonnet-20250929`), the dated identity OpenRouter's analytics use. The traffic analytics report under a variant is a service of its own, its permaslug followed by the variant (e.g. `anthropic/claude-4.5-sonnet-20250929:batch`). Its model is that identifier in the `openrouter` vocabulary (e.g. `openrouter:anthropic/claude-4.5-sonnet-20250929`, see [`Term`](../type-glossary.md#term)), and its provider is the model's author (e.g. `openrouter:anthropic`).
- **Activity**: prompt tokens as input, the cached part of the prompt as cached input, and completion tokens (reasoning included) as output. Requests are counted by OpenRouter. The spend is OpenRouter's `total_usage`, in USD, credits and BYOK alike, per model and variant; it is what the [LLM OpenRouter Cost module](llm-openrouter-cost.md) or the [LLM Metrics module](llm-metrics.md) prices the service at.
- **Models**: the profile's `models` are [terms](../type-glossary.md#term), resolved into the `openrouter` vocabulary before querying. A model nothing names in that vocabulary is left out, with a warning in the logs; a profile left with no model queries nothing. A model keeps the traffic of its variants too, a variant only its own. When the evaluation is restricted to some services, only those services are kept, within the profile's models.
- **Bucketing**: OpenRouter counts by the day from midnight UTC, by the hour, and by the minute at the finest. The widest buckets falling whole into the evaluation's slots are used: daily ones for whole days starting at midnight UTC, hourly ones for whole hours starting at the start of an hour, minute ones for whole minutes, and hourly ones for a range of a single slot whatever its start. Other slots, e.g. 30 seconds, fail the evaluation. Hourly and minute buckets are read from raw generations, which OpenRouter serves 31 days at a time at most, so a longer range is read in several queries. A query truncated by OpenRouter's row limit is read again in halves.
- **Empty usage**: time slots without any reported traffic produce no activity, so an asset with no traffic over the evaluated range yields no evaluation.

## Basic Setup

A minimal configuration accounting for the whole OpenRouter organization, with the management key resolved from the secret provider.

```yaml
id: "openrouter-org"
environment-id: "production"
settings:
  management-key: "secrets.openrouter.management-key"
profile:
  location: "USA"
```

## Advanced Setup

### Per-Workspace Scoping

Each team routes its traffic through its own OpenRouter workspace, and each team's footprint is tracked as a separate asset.

```yaml
---
# Asset 1: Customer Support Assistant Workspace
id: "openrouter-support"
environment-id: "production"
settings:
  management-key: "secrets.openrouter.management-key"
profile:
  location: "FRA"
  workspace-ids:
    - "support"

---

# Asset 2: R&D Agents, restricted to the models they rely on
id: "openrouter-research"
environment-id: "production"
settings:
  management-key: "secrets.openrouter.management-key"
profile:
  location: "USA"
  workspace-ids:
    - "research"
  models:
    - "openrouter:anthropic/claude-4.5-sonnet-20250929"
    - "openrouter:qwen/qwen3-32b-04-28"
```
