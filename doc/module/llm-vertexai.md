# LLM Vertex AI Module

| Property           | Value                                                      |
|--------------------|------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.llm-vertexai`                   |
| **Family**         | `LLM`                                                      |
| **Java Class**     | `tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule` |
| **Components**     | `activity-resolver` (`LLMVertexAIActivityResolver`), `referential`        |
| **Vocabulary**     | `vertexai`: the model ids Cloud Monitoring reports, and the provider `google` |

## Description

The **LLM Vertex AI Module** queries the [Google Cloud Monitoring API](https://cloud.google.com/monitoring/api/v3) (`projects.timeSeries.list`) on demand to retrieve the input and output tokens of LLM workloads running on Google Cloud, such as Gemini models served through Vertex AI.

Unlike source-based modules, it does not poll nor persist metrics in Wombat's metric store: usage is fetched from Google whenever an evaluation or a timeline is requested.

Use this module when:
- You consume Gemini or other Vertex AI publisher models and want to track their real token usage.
- You serve models on Google Cloud infrastructure exposing token metrics to Cloud Monitoring.
- You want evaluations based on measured usage without running a metric collector, authenticated either with a service-account key or with Application Default Credentials.

### Authentication

Requests are authenticated with an OAuth2 bearer token scoped to `https://www.googleapis.com/auth/monitoring.read`. The identity you use must have permission to read time series in the selected scope and access the relevant monitored projects (for example through `roles/monitoring.viewer`).

You can provide it in two ways:

- **Service-account key**: when `credentials-key` is set, the referenced secret must resolve to the full JSON content of a Google service-account key.
- **Application Default Credentials**: when `credentials-key` is omitted, credentials are resolved through [ADC](https://cloud.google.com/docs/authentication/application-default-credentials) (`GOOGLE_APPLICATION_CREDENTIALS`, workload identity, attached service account, etc.).

## Configuration Specification

The module registers the asset type `tech.illuin.wombat-module.llm-vertexai` with a profile configuration (`LLMVertexAIProfile`). Its settings are `LLMVertexAISettings`.

For cross-cutting data formats such as `Country`, `ModelProviderId` and `ModelId`, refer to the [Generic Type Glossary](../type-glossary.md).

```yaml
id: "vertex-gemini-flash" # required - Unique identifier for the asset.
environment-id: "production" # required - Identifier of the environment (e.g. `production`, `staging`).
settings:
  google-url: "https://monitoring.googleapis.com" # `String`, Required - Base URL of the Cloud Monitoring API.
  resource-name: "projects/my-gcp-project" # `String`, Required - projects/<id>, folders/<id>, or organizations/<id>.
  credentials-key: "secrets.google.service-account" # `SecretKey`, Optional(default: null) - Secret resolver key for a service-account JSON key. Falls back to Application Default Credentials when omitted.
  proxy-url: "http://proxy.corp.internal:8080" # optional (default: null) - HTTP corporate proxy URL; must include a host and a port.
profile: # `LLMVertexAIProfile`, Required - LLM profile and Cloud Monitoring query configuration.
  models: # optional (default: all models) - Restricts the usage report to these model identifiers.
    - "gemini-2.0-flash"
  output-tokens-per-request: 500 # optional (default: 500) - Average output tokens per request, used to derive the request count (must be strictly positive).
```

### Behavior

- **Services**: each model becomes a service of the asset, identified by its Vertex AI model id. Its model is that id in the `vertexai` vocabulary (e.g. `vertexai:gemini-2.5-pro`, see [`Term`](../type-glossary.md#term)), and its provider is `vertexai:google`, the one term the referential lists.
- **Activity**: tokens are read from `aiplatform.googleapis.com/publisher/online_serving/token_count`, with its `input` and `output` token types. Cloud Monitoring does not tell cached input tokens apart. The request count is estimated as `output tokens / output-tokens-per-request`, use separate assets if this average differs between your models.
- **Models**: the optional `models` list narrows the query by `resource.labels.model_user_id`, all visible models are read if it is omitted or empty. The module builds the Cloud Monitoring filter itself: you can't supply your own, and there is no `dynamic-profile`.
- **Location**: the country of a model is that of the Google region serving it, as reported by Cloud Monitoring, or the world when the region is global or unknown. There is no setting for it, and no region filter.
- **Bucketing**: each time range is queried with pagination, aligned on its resolution (`ALIGN_SUM` / `REDUCE_SUM`) and grouped by model and region. Each aligned point is attributed to the slot ending at its `endTime`.

Note that Cloud Monitoring rejects alignment periods shorter than 60 seconds and only retains most metrics for 6 weeks: use a resolution of at least one minute, and stay within the retention window.

### Scope

`resource-name` selects what is queried, with one of the [resource names accepted by Google's time-series API](https://docs.cloud.google.com/monitoring/api/ref_v3/rest/v3/projects.timeSeries/list):
- `projects/<project-id-or-number>`
- `folders/<folder-id>`
- `organizations/<organization-id>`

A folder or an organization does not guarantee that you will see the Vertex AI metrics of every project below it: metric availability and permissions still apply. If some are missing, use a project scope instead.

## Basic Setup

A minimal configuration resolving the input and output tokens of a Gemini model using Application Default Credentials.

```yaml
id: "vertex-gemini-flash"
environment-id: "production"
settings:
  google-url: "https://monitoring.googleapis.com"
  resource-name: "projects/my-gcp-project"
profile:
  models: ["gemini-2.0-flash"]
  output-tokens-per-request: 500
```

## Advanced Setup

### Multiple Gemini Models with a Dedicated Service Account

In an enterprise environment, several Gemini models are consumed from a shared Google Cloud project. Wombat runs outside Google Cloud and authenticates with a dedicated read-only service account whose JSON key is managed via Wombat's secret provider.

The example below tracks two models as separate services under one asset. Both use the same average response length.

```yaml
id: "vertex-gemini"
environment-id: "production"
settings:
  google-url: "https://monitoring.googleapis.com"
  resource-name: "projects/corp-ai-platform"
  credentials-key: "secrets.google.wombat-reader"
profile:
  models: ["gemini-2.5-pro", "gemini-2.0-flash"]
  output-tokens-per-request: 500
```

### Corporate Proxy

Set `proxy-url` on the asset to route both Cloud Monitoring requests and OAuth credential token requests through an HTTP proxy, including HTTPS CONNECT tunneling. Omit it for the default HTTP transport.

A few things to note:
- proxy credentials, paths (other than `/`), query parameters and fragments are not supported
- if your workload credentials use a local metadata service, make sure the proxy can reach it, or use service-account credentials instead

```yaml
proxy-url: "http://proxy.corp.internal:8080"
```
