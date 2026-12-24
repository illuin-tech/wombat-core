# Wombat Generic Type Glossary

This document serves as a reference for generic domain types, structures, enums, and data formats used across `wombat-core` and core module configurations.

Property names follow the format: configuration files (YAML) are written in kebab-case (e.g. `instance-type`), and JSON payloads (e.g. the API) in camelCase (e.g. `instanceType`).

## 1. Core Identity Types

### `ServiceFamily`

Represents a category of services which exhibit specific properties that define what their activity consist of ; for instance the activity of an `LLM` is defined in Wombat by its token counts and the number of requests made.
Some parts of the Wombat pipeline will need to check the ServiceFamily in order to delegate data processing to the appropriate implementation.

- **Supported Values**:
  - `KUBERNETES_CONTAINER`
  - `LLM`

### `AssetType`

The unique coordinates of a class of `Assets`.

It is currently composed of the following properties:
- a name, structured similarly to maven coordinates with a `groupId` (e.g. `com.somecompany`), an `artifactId` (e.g. `my-module-library`) and a `localName` (e.g. `super-duper-module`) 
- an `ActivityRegime` (see [below](#activityregime))
- a `ServiceFamily` (see [above](#servicefamily))

### `AssetIdentity`

The unique coordinates of an `Asset` instance.
This is critical for internal orchestration purposes but also communicated in output data such as `AssetActivity` and `AssetEvaluation`.

It is currently composed of the following properties:
- the asset `id`
- the asset `environmentId`
- the asset `type`, see [`AssetType`](#assettype)

### `SecretKey`

The name under which a credential is bound in the configured secret resolver (e.g. the environment variable `WOMBAT_ASSET_SECRET_<key>`), never the credential itself: it is safe to store, log and review.

- **Format**: a non-blank string (e.g. `secrets.anthropic.admin-key`); an empty value means no secret, for optional keys.
- **Usage**: Used by assets requiring credentials, such as the `admin-key` of an Anthropic asset or the `password-key` of a Prometheus asset.

## 2. Temporal & Time Types

### `TimeRange`

Represents a closed time window between a starting timestamp and an ending timestamp in ISO-8601 format (UTC), with an optional sampling resolution (precision step) for partitioning or evaluating temporal intervals.

- **Structure**:
  ```yaml
  start: "2026-01-15T10:00:00Z" # required - ISO-8601 start instant.
  end: "2026-01-15T11:00:00Z" # required - ISO-8601 end instant.
  resolution: "PT1H" # optional (default: end - start) - Sampling resolution / precision step for interval partitioning (ISO-8601 duration e.g. `PT1M`, `PT15M`, `PT1H`).
  ```
- **Usage**: Used in `KubernetesActivityData` and `LLMActivityData` to delineate evaluation boundaries and discretization precision.

### `Period`

Represents a polling or sampling interval as a human-readable duration string consisting of an integer followed by a unit suffix.

- **Format**: `<value><unit>`
- **Supported Units**:
  - `s` : seconds (e.g. `30s`)
  - `m` : minutes (e.g. `1m`, `5m`)
  - `h` : hours (e.g. `1h`, `12h`)
- **Usage**: Used in source asset configurations (e.g. `kubernetes-api`, `llm-prometheus`) to set metric polling cadence.

### `Duration`

Standard ISO-8601 duration format used for timeouts and task execution lengths.

- **Format**: `PnDTnHnMn.nS` (e.g. `PT10S` for 10 seconds, `PT1H30M` for 1 hour 30 minutes, `PT4H` for 4 hours).
- **Usage**: Used in HTTP read timeouts (`kubernetes-api`) and batch scenario durations (`kubernetes-static`).

### `ZoneId`

Standard IANA timezone identifier string.

- **Format**: `String` (e.g. `UTC`, `Europe/Paris`, `America/New_York`, `Europe/Berlin`, `Asia/Tokyo`).
- **Default**: Typically defaults to `UTC` if omitted.
- **Usage**: Used in static profile configurations (`kubernetes-static`, `llm-static`) and `ApplicabilityFilter`.

## 3. Infrastructure & Hardware Types

### `Lifetime`

Operational hardware lifespan of server equipment, serialized as a duration string with unit suffix.

- **Format**: `<value><unit>` (e.g. `5y` for 5 years, `60m` for 60 months, `1825d` for 1825 days, `43800h` for 43800 hours).
- **Usage**: Used across all server hardware profiles to calculate embodied manufacturing emissions amortized over server lifetime.

### `Country`

Geographical country location code, adhering to ISO 3166-1 alpha-3 (or alpha-2).

- **Format**: 3-letter (or 2-letter) country code (e.g. `FRA`, `USA`, `DEU`, `SWE`, `GBR`, `IRL`).
- **World**: `XXX` stands for the world as a whole.
- **Usage**: Used in server and cloud asset profiles to resolve localized carbon intensity factors (grid emissions).

### `ServerProviderId`

The infrastructure provider of a server, as a [`Term`](#term).

- **Boavizta's providers**: `aws` (Amazon Web Services), `azure` (Microsoft Azure), `gcp` (Google Cloud Platform), `ovhcloud` (OVHcloud), `scaleway` (Scaleway). A provider Boavizta does not know fails the asset's evaluation, saying so.
- **Usage**: Used in cloud server profiles to look up instance architecture specifications and manufacturing footprints in the Boavizta dataset.

### `CloudInstanceId`

The instance type of a cloud server, as a [`Term`](#term), e.g. `m5.xlarge`, `n2-standard-4`.

- **Usage**: Used in cloud server profiles, with their `ServerProviderId`, to look up the instance in the Boavizta dataset.

### `Term`

The name of a thing in a vocabulary, i.e. the names some system gives to things (the model ids of a vendor's API, the providers Ecologits knows…).

- **Format**: `vocabulary:key`, e.g. `hf:Qwen/Qwen3-32B`. The vocabulary is lowercase letters, digits and hyphens, starting with a letter.
- **Wombat's vocabulary**: a term naming no vocabulary belongs to `wombat`, so `anthropic` and `wombat:anthropic` are the same term. Wombat reads both, and always writes the prefix.
- **Keys containing a `:`**: what precedes the first `:` is only read as a vocabulary when it has the right format.
  - `anthropic.claude-3-5-sonnet-20240620-v1:0` is a key as a whole
  - a key that would otherwise read as another vocabulary keeps its prefix, e.g. `wombat:llama3:8b`

A term may name any vocabulary. The built-in modules declare these:

| Vocabulary | Holds |
|---|---|
| `anthropic` | the model ids of [llm-anthropic](module/llm-anthropic.md) |
| `openai` | the model ids of [llm-openai](module/llm-openai.md) |
| `vertexai` | the model ids of [llm-vertexai](module/llm-vertexai.md) |
| `openrouter` | the models of [OpenRouter's catalog](module/llm-openrouter.md) by permaslug and variant, and their authors |
| `ecologits` | the providers and models the [Ecologits](module/ecologits.md) API takes |
| `boavizta` | the cloud providers and instance types the [BoaviztAPI](module/boavizta.md) takes |
| `modelsdev` | the labs and canonical model ids of the [models.dev](module/models-dev.md) catalog |
| `hf` | the repository ids of the [Hugging Face Hub](module/huggingface.md) |
| `openmodels` | the providers and models of the [OpenModels](module/openmodels.md) registry, and the models as each provider serves them |
| `ovhcloud` | OVHcloud itself, and the instance types of its [Public Cloud catalog](module/ovhcloud.md) |
| `scaleway` | Scaleway itself, and the instance types of its [product catalog](module/scaleway.md) |

Components calling a system with a vocabulary of its own need to translate terms into it. They rely on the `TermResolver` of the host for that, e.g. to find that `anthropic:claude-sonnet-4-5` is `ecologits:claude-sonnet-4-5`.
What happens when a term has no known equivalent depends on the module: Ecologits leaves the service out of the impact, while Boavizta is sent the key as it is.

### `TermEntry`

A term a module's referential knows, with what its vocabulary says about it: a `name` to show, when the vocabulary gives one, and `metadata`.

- **Metadata keys**: they are in kebab-case and belong to the vocabulary, you will find them in the documentation of each module.
- **Metadata values**: each has one of the types below, so that a host can store, sort and compare them without the module's classes. It is up to the referential to convert what its system returns, e.g. billions of parameters into a count.

  | Type | Holds | Written |
  |---|---|---|
  | `text` | a string | `{"type": "text", "value": "moe"}` |
  | `numeric` | a number, with the symbol of its unit, none on a count | `{"type": "numeric", "value": 200, "unit": "W"}` |
  | `numeric-range` | bounds a vocabulary gives for a figure it does not know exactly | `{"type": "numeric-range", "min": 70000000000, "max": 405000000000, "unit": null}` |
  | `flag` | a boolean | `{"type": "flag", "value": true}` |
  | `price` | an amount in one currency; what it is the price of is up to the key | `{"type": "price", "money": {"USD": 3.0}}` |
  | `time-span` | a duration, in ISO-8601 | `{"type": "time-span", "value": "PT5M"}` |
  | `timestamp` | an instant, in ISO-8601 | `{"type": "timestamp", "value": "2026-09-29T00:00:00Z"}` |
  | `term` | another term, with its format, e.g. the provider of a cloud instance type | `{"type": "term", "term": "boavizta:aws", "format": "server-provider-id"}` |
  | `items` | what a vocabulary says several of, in its order, none of them `items` | `{"type": "items", "items": [{"type": "text", "value": "…"}]}` |

### `ModelProviderId`

The provider of a model, as a [`Term`](#term).

- **Ecologits' providers**: `anthropic`, `mistralai`, `openai`, `huggingface_hub` (open weights, whose model is a Hugging Face repository id), `cohere`, `google_genai`. Any other provider is fine too: Ecologits estimates a model under the provider listing it, whoever serves it.
- **Usage**: Used in LLM profiles (`llm-prometheus`, `llm-static`, `llm-simulated`) and LLM activity.

### `ModelId`

A model, as a [`Term`](#term), e.g. `claude-sonnet-4-6`, `hf:Qwen/Qwen3-32B`.

- **Usage**: Used in LLM profiles (`llm-prometheus`, `llm-static`, `llm-simulated`) and LLM activity. A model Ecologits has no estimation for leaves its service out of the impact, with a warning.

## 4. Activity & Metric Types

### `ActivityRegime`

Defines the operational provenance of workload activity data.

- **Supported Values**:
  - `MODELED` : Synthetic, projective, or simulated activity derived from mathematical scenarios or what-if inputs.
  - `MEASURED` : Telemetry data polled or queried from live cluster APIs or metric stores.
- **Usage**: Present in `KubernetesActivityData` and `LLMActivityData`.

### `CPUUsage`

Polymorphic structure representing server or container CPU consumption.

#### `NanocoresCPUUsage`

Specifies absolute CPU compute consumption measured in nanocores ($10^{-9}$ cores, where $1\text{ core} = 1{,}000{,}000{,}000\text{ nanocores}$).

```yaml
type: "nanocores" # required - Discriminator type identifier.
nanocores: 2500000000 # required (when type is nanocores) - CPU compute consumed in nanocores (2.5 cores).
```

#### `RelativeCPUUsage`

Specifies proportional CPU compute load as a fractional ratio of total server capacity ($0.0 \le \text{ratio} \le 1.0$).

```yaml
type: "relative" # required - Discriminator type identifier.
ratio: 0.35 # required - Fractional capacity utilization (35% capacity).
```

### `ContainerLocation`

Cluster location and namespace metadata for a microservice or container workload.

- **Structure**:
  ```yaml
  id: "production-cluster-01" # required - Target Kubernetes cluster identifier.
  namespace: "payments" # required - Kubernetes namespace.
  ```
- **Usage**: Used in `KubernetesActivityData` container location mappings.

### `LLMServiceActivity`

Workload volume metrics associated with a specific generative AI microservice.

- **Structure**:
  ```yaml
  provider: "openai" # required - Model provider, a `ModelProviderId`.
  model: "gpt-4o" # required - Model, a `ModelId`.
  location: "USA" # required - ISO 3166-1 alpha-3 (or alpha-2) country code.
  tokens: # required - Token counts by kind (`TokenUsage`), a kind left out being one its source does not measure.
    INPUT: 45000000 # optional - Every prompt token, read from a cache or not.
    CACHED_INPUT: 30000000 # optional - The prompt tokens read from a cache, which INPUT counts as well.
    OUTPUT: 1500000 # optional - Every generated token, reasoning included.
  request-count: 4500.0 # required - Total number of inference API requests.
  spend: # optional - What the service cost, as its source reports it (`Money`); absent when it reports none, a free service costing 0.
    USD: 12.5
  ```
- **Usage**: Used in `LLMActivityData` services mapping.

### `Money`

An amount per ISO 4217 currency code, e.g. `{"EUR": 12.5, "USD": 3.0}`. Amounts in different currencies are kept apart, never converted; an empty one means nothing was priced or reported.

- **Usage**: the spend of an `LLMServiceActivity` or a Kubernetes container, a cost (`AssetCost`, `ServiceCost`), a `price` metadata value (one currency).

## 5. Scenario & Temporal Modeling Types

### `ApplicabilityFilter`

Calendar and temporal filtering rules restricting when a static scenario is active.

- **Structure**:
  ```yaml
  days-of-week: [MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY] # optional - Active days of the week.
  months: [JANUARY, FEBRUARY] # optional - Active calendar months.
  ```
- **Supported `days-of-week` Values**: `MONDAY`, `TUESDAY`, `WEDNESDAY`, `THURSDAY`, `FRIDAY`, `SATURDAY`, `SUNDAY`.
- **Supported `months` Values**: `JANUARY`, `FEBRUARY`, `MARCH`, `APRIL`, `MAY`, `JUNE`, `JULY`, `AUGUST`, `SEPTEMBER`, `OCTOBER`, `NOVEMBER`, `DECEMBER`.

### `Curve`

Mathematical distribution curve defining daytime user traffic profiles between opening and closing hours in `user_activity` scenarios.

- **Supported Values**:
  - `bell` : Standard Gaussian-like bell distribution peaking in the middle of the active window.
  - `sinusoidal` : Smooth sinusoidal arc across the active window.
  - `trapezoidal` : Rapid ramp-up to peak load, sustained plateau, and ramp-down.
- **Default**: `bell`
- **Usage**: Used in `user_activity` scenarios (`kubernetes-static`, `llm-static`).

### `Smoothing`

Transition smoothing curve applied to the onset and completion of scheduled batch jobs in `batch_activity` scenarios.

- **Supported Values**:
  - `none` : Step function with instant transition between baseline and peak load.
  - `linear_ramp` : Linear interpolation ramp at the start and end of the execution window.
  - `smooth_step` : Hermite polynomial smooth step ($S$-curve) transition.
- **Default**: `none`
- **Usage**: Used in `batch_activity` scenarios (`kubernetes-static`, `llm-static`).
