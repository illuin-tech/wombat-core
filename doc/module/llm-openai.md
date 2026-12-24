# LLM OpenAI Module

| Property           | Value                                                        |
|--------------------|--------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.llm-openai`                       |
| **Family**         | `LLM`                                                        |
| **Java Class**     | `tech.illuin.wombat.module.llm_openai.LLMOpenAIModule`       |
| **Components**     | `activity-resolver` (`LLMOpenAIActivityResolver`), `referential` |
| **Vocabulary**     | `openai`: the model ids of the OpenAI API, as its usage report names them, and the provider `openai` |

## Description

The **LLM OpenAI Module** queries the [OpenAI organization usage API](https://platform.openai.com/docs/api-reference/usage) on demand to retrieve tokens and request counts per model over the evaluated time range.

Usage is fetched whenever an evaluation or timeline is requested and is not polled or persisted in Wombat's metric store. Tokens and model request counts are both measured directly from the usage reports of completions (chat completions and responses) and embeddings. Images, audio and moderations are not counted.

Use this module when:
- Your organization consumes models through the OpenAI API and has an Admin API key.
- You want measured token and request volumes without deploying a gateway or exposing Prometheus metrics.
- You need to scope usage to selected models, projects or API keys.

## Configuration Specification

The module registers the asset type `tech.illuin.wombat-module.llm-openai` with a profile configuration (`LLMOpenAIProfile`). Its settings are `LLMOpenAISettings`.

```yaml
id: "openai-org" # required - Unique identifier for the asset.
environment-id: "production" # required - Identifier of the environment.
settings:
  admin-key: "secrets.openai.admin-key" # required - Secret resolver key for an OpenAI Admin API key.
  api-url: "https://api.openai.com" # optional (default: https://api.openai.com) - Base URL of the OpenAI API.
  proxy-url: "http://proxy.corp.internal:8080" # optional (default: null) - HTTP corporate proxy URL.
profile: # required - Usage scope and impact location.
  location: "USA" # optional (default: USA) - ISO 3166-1 alpha-3 (or alpha-2) country code where inference is assumed to occur.
  models: # optional (default: all models) - Restricts usage to these model identifiers.
    - "gpt-4o"
  project-ids: # optional (default: all projects) - Restricts usage to these OpenAI project identifiers.
    - "proj_abc123"
  api-key-ids: # optional (default: all API keys) - Restricts usage to these API key identifiers.
    - "key_abc123"
```

### Behavior

- **Services**: each model reported by OpenAI becomes a service identified by its model identifier, with `openai` as provider.
- **Activity**: input tokens, cached input tokens (counted in the input as well), output tokens and model requests are taken directly from the usage report.
- **Embeddings**: a service of an embedding model counts input tokens and requests, and no output tokens. Ecologits estimates from output tokens, so it leaves the service out of the impact, with a warning.
- **Bucketing**: usage is fetched with daily buckets for whole-day evaluation resolutions and hourly buckets otherwise. Buckets are attributed to the matching evaluation slot.
- **Empty usage**: slots without reported usage produce no activity.

## Basic Setup

```yaml
id: "openai-org"
environment-id: "production"
settings:
  admin-key: "secrets.openai.admin-key"
profile:
  location: "USA"
```

## Advanced Setup

### Project and Model Scoping

Scope an asset to a project's API keys and the model used by that workload. The Admin API key is resolved through Wombat's secret provider.

```yaml
id: "openai-support"
environment-id: "production"
settings:
  admin-key: "secrets.openai.admin-key"
  proxy-url: "http://proxy.corp.internal:8080"
profile:
  location: "USA"
  models: ["gpt-4o-mini"]
  project-ids: ["proj_support"]
  api-key-ids: ["key_support_prod"]
```
