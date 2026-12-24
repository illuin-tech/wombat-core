# Wombat Core <img src="https://github.com/illuin-tech/wombat/blob/master/doc/resources/wombat/medium-mask.png?raw=true" align="top" height="40"/>

[![Maven Build](https://github.com/illuin-tech/wombat-core/actions/workflows/maven-build.yml/badge.svg?branch=master)](https://github.com/illuin-tech/wombat-core/actions/workflows/maven-build.yml)
[![Maven Central Version](https://img.shields.io/maven-central/v/tech.illuin/wombat-core)](https://central.sonatype.com/artifact/tech.illuin/wombat-core)
[![javadoc](https://javadoc.io/badge2/tech.illuin/wombat-core/javadoc:core.svg)](https://javadoc.io/doc/tech.illuin/wombat-core)
[![javadoc](https://javadoc.io/badge2/tech.illuin/wombat-core-module/javadoc:modules.svg)](https://javadoc.io/doc/tech.illuin/wombat-core-module)
[![codecov](https://codecov.io/gh/illuin-tech/wombat-core/graph/badge.svg?token=T141JE2VMY)](https://codecov.io/gh/illuin-tech/wombat-core)
![GitHub](https://img.shields.io/github/license/illuin-tech/wombat-core)

Wombat Core is the Java library powering [Wombat Carbon Tracker](https://github.com/illuin-tech/wombat).

It is distributed separately in order to:
* make it possible to build [custom extensions](https://github.com/illuin-tech/wombat#custom-extensions)
* make it possible to run the core engine [outside of the quarkus app](#custom-core)

## Installation

The library requires Java 21+ and adding the following in your `pom.xml`:

```xml
<dependency>
    <groupId>tech.illuin</groupId>
    <artifactId>wombat-core</artifactId>
    <version>0.36.0</version>
</dependency>
```

Additionally, some optional (but highly recommended) extension libraries can be added, at the time of this writing this includes `wombat-core-module` which, as the name suggests, contains a few implementations enabled by default in the [Wombat application](https://github.com/illuin-tech/wombat).  

## Core Principles

First, you may want to have a look at our [concept definition dump](doc/concept-definition.md) which lists the objects Wombat aims at modeling and manipulating.

From there, we can describe the `wombat-core` library from a more logical point of view ; it consists of a `WombatCore` split into two hemispheres:

* the `AssetMonitor` for aggregating activity data samples ; it is designed to be triggered periodically in an asynchronous fashion and will coordinate metric polling
* the `AssetEvaluator` for making environmental footprint (and financial cost) estimates based on measured and/or modeled activity data

_An overview:_

```mermaid
flowchart LR
    CORE_SETUP[WombatCore\nSetup]
    ASSET_DECLARATION[Asset\nConfiguration]

    subgraph SAMPLING[AssetMonitor: Activity Data Sampling]
        direction LR
        subgraph SOURCE[Wombat Sources]
            direction LR
            SOURCE_ORCHESTRATOR[Source\nOrchestration]
            
            SOURCE_A[WombatSource A]
            SOURCE_B[WombatSource B]
            SOURCE_C[WombatSource C]

            SOURCE_ORCHESTRATOR-->SOURCE_A
            SOURCE_ORCHESTRATOR-->SOURCE_B
            SOURCE_ORCHESTRATOR-->SOURCE_C
        end
        STORAGE_ACTIVITY[(Metrics Store)]

        SOURCE==>STORAGE_ACTIVITY
    end

    CALL{{Evaluation call}}

    subgraph ESTIMATION[AssetEvaluator: Activity Data Evaluation]
        direction LR

        subgraph ACTIVITY[Wombat Activity Resolvers]
            direction LR
            ACTIVITY_RESOLVER_A[WombatActivity\nResolver A]
            ACTIVITY_RESOLVER_B[WombatActivity\nResolver B]
        end

        subgraph IMPACT_FINOPS[Wombat Cost Resolvers]
            direction LR
            FINOPS[Cost Resolving]
            FINOPS --> COST_EVAL_RESOLVER_A[WombatEvaluation\nResolver C]
            FINOPS --> COST_EVAL_RESOLVER_B[WombatEvaluation\nResolver D]
        end

        subgraph IMPACT_GREENOPS[Wombat Impact Resolvers]
            direction LR
            GREENOPS[Impact Resolving]
            GREENOPS --> IMPACT_EVAL_RESOLVER_A[WombatEvaluation\nResolver A]
            GREENOPS --> IMPACT_EVAL_RESOLVER_B[WombatEvaluation\nResolver B]
        end

        ACTIVITY ==>|GreenOps| IMPACT_GREENOPS
        ACTIVITY ==>|FinOps| IMPACT_FINOPS
    end

    GREENOPS_RESULT{{Multi-criteria Estimate\nkgCO2eq / MJ / kgSbeq}}
    FINOPS_RESULT{{Cost Estimate\n€ / $ / ¥}}

    %% Cross-Process Data Flows
    CORE_SETUP ==> ASSET_DECLARATION
    ASSET_DECLARATION ==> SAMPLING
    SAMPLING -.-> CALL
    CALL ==> ACTIVITY
    IMPACT_GREENOPS ==> GREENOPS_RESULT
    IMPACT_FINOPS ==> FINOPS_RESULT

    classDef configStyle fill:#cfd8dc88,stroke:#78909c,stroke-width:2px,color:#000
    classDef samplingStyle fill:#e3f2fd88,stroke:#64b5f6,stroke-width:2px,color:#000
    classDef triggerStyle fill:#ef5350ee,stroke:#c62828,stroke-width:2px,color:#fff
    classDef activityStyle fill:#ffe0b288,stroke:#ff9800,stroke-width:2px,color:#000
    classDef greenopsStyle fill:#e8f5e988,stroke:#81c784,stroke-width:2px,color:#000
    classDef finopsStyle fill:#fff9c488,stroke:#fdd835,stroke-width:2px,color:#000

    class CONFIG configStyle
    class SOURCE samplingStyle
    class CALL triggerStyle
    class ACTIVITY activityStyle
    class IMPACT_GREENOPS greenopsStyle
    class IMPACT_FINOPS finopsStyle
    class GREENOPS_RESULT greenopsStyle
    class FINOPS_RESULT finopsStyle
``` 

The `WombatCore` is configured by way of `WombatModules` which are declarative structures exposing one or more [subcomponents](#core-components).

There are ["core" modules](#core-modules) which are shipped as part of the `wombat-core-module` library, but you can create [custom modules](#custom-module) in order to accommodate your requirements. 

### Core Components

Wombat relies on three fundamental component interfaces representing distinct stages of the collection and evaluation pipeline:
* `WombatSource` are triggered periodically by the `AssetMonitor`, they are expected to poll telemetry endpoints (e.g. Kubernetes API, Prometheus metrics, etc.) and return `MetricData` to be persisted
* `WombatActivityResolver` are activity data aggregators, they compute a standardized representation of `AssetActivity` with `ActivityData` data-points (e.g. CPU nanocores, LLM token counts) from historical metrics or modeled profiles
* `WombatEvaluationResolver` are evaluation engines, they turn one bucket of `ActivityData` into either:
  * multi-criteria environmental footprints (`AssetImpact`, a `Footprint` per service)
  * or financial costs (`AssetCost`, a `Money` per service, its currencies kept apart)

A module can also provide a `WombatProfileResolver`, for assets that leave [their profile to be inferred](#inferred-profiles).

#### What components work with

Components are handed an asset's `AssetIdentity` rather than the `Asset` itself, because what the asset declares may have changed over the range they work on.

Instead, they get what it declares separately:
* its `Profile` is its hardware and usage, e.g. the nodes its cluster runs on. It may change over time, so they get the one the asset had over what they resolve
* its `Settings` (`Asset#settings()`) are how the asset is reached, e.g. the scope a usage API is queried over, or the namespaces a profile is inferred from. They always get the current ones

In practice:

| Component                  | Profile                                                        | Also receives                                |
|----------------------------|----------------------------------------------------------------|----------------------------------------------|
| `WombatSource`             | the current one, just resolved if it has to be inferred        | the `heartbeat` and the `lastActivation`     |
| `WombatActivityResolver`   | all those the asset had over the range, as a `Versioned`       | a `TimeRange` and an optional `AssetFilter`  |
| `WombatEvaluationResolver` | the one the asset had over the bucket                          | the `ActivityData` of that bucket            |
| `WombatProfileResolver`    | the declared one, which says what to infer                     |                                              |

A few things to note about `Settings`:
* they are an instance of the `settingsClass()` of the asset's module, or `Settings.NONE` when it declares none
* a module can have settings of its own, they are of that same class
* what a factory needs to build a component (URLs, proxies, secret keys) belongs there too

#### Inferred profiles

An asset can leave its profile to be inferred, e.g. to have the hardware of a Kubernetes cluster read from its nodes.

A module supporting this provides:
* a profile implementing `InferableProfile`, for assets to declare. It also tells an app reading the asset that its profile is inferred
* a `WombatProfileResolver`, which finds the actual profile
* `Monitorable` settings, since only an asset polled by the monitor can have its profile inferred (`WombatCore` checks this when it registers the module)

On each heartbeat of such an asset, the `AssetMonitor`:
1. resolves its profile, fetched anew each time
2. submits it to the [`VersionHistory`](#profile-history)
3. polls the asset's source with it, so that every sample is covered by a profile resolved before it

If no profile-resolver accepts the asset, or if it fails, the monitor logs why and polls with the declared profile.

The resolver returns a `ResolvedProfile`, which holds:
* `profile`: one of the module's own profiles, which its profile class can read back
* `origin`: where the profile comes from, `ProfileOrigin.INFERRED` if the module has nothing more precise to say
* `warnings`: what the resolver had to assume

You will find the last two on the resulting impact (`AssetImpact.profileOrigin` and `warnings`).

Core only defines `ProfileOrigin.DECLARED` and `ProfileOrigin.INFERRED`, modules define their own for the profiles they infer.
Each origin has a label and a description, serialized along with its name and read back as a `RecordedOrigin`.

#### Profile history

Since profiles change, the past has to be evaluated with the profile an asset had back then.
This is the role of the `VersionHistory`, which keeps two timelines for each asset:
* `profiles`: the profiles the asset declared, as a `Versioned`
* `inferred`: the profiles resolved from them, as a `SparseVersioned`, with none where the asset declared no `InferableProfile`

The `AssetEvaluator` reads them before calling any resolver. It works with the resolved profiles, and the declared ones where there are none (`SparseVersioned#orElse`):
1. it resolves the activity of the asset in one call, with the timeline of its profiles
2. it evaluates each bucket with the profile the asset had over it

Note that the evaluator never infers a profile itself: a bucket still holding an `InferableProfile` fails as not inferred.
A bucket also fails if the evaluation resolver rejects its profile (`acceptProfile`).

Each call is handed its own values, so concurrent reports and evaluations never mix them.

If you write an activity resolver, here is what you can do with a `Versioned`:
* `at(bucket)` gives the version active at the middle of a bucket, e.g. to read the profile of each slot
* `over(range)` gives the versions over a range, e.g. to make one query per version. They are aligned on the buckets of the range: if a change falls into a bucket, the version active at its middle is used
* `as(type)` casts the versions to your module's own class
* `current()` gives the version the asset has now or, among resolved profiles, the last one resolved by the end of the range. Only use it for what never changes a figure, e.g. a log line

#### Keeping your own history

By default, Wombat uses an `InMemoryVersionHistory`. It only keeps the last profile resolved for each asset, for as long as the asset declares the profile it was resolved from.

If you want to keep more than that, you can provide your own `VersionHistory` in the [`WombatServices`](#now-assemble-the-wombatcore).
The monitor calls its `submit` method, which should follow a few rules:
* a submission is ignored if the asset doesn't declare the profile it was resolved from any more
* if it holds the same profile as the open version, it only updates its origin and warnings
* if it comes after a period without any resolved profile, it covers that period from its start. When nothing was resolved before, that is when the asset began declaring the profile it was resolved from
* a resolved version ends when the asset's declared profile changes

Record a `ResolvedProfile` in three parts (its profile, origin and warnings), never as a whole: a profile only keeps the type id needed to read it back when it is written as itself.

### Core Modules

Core modules provide ready-to-use implementations of asset types and their associated components. For details on shared data structures, time formats, and enums used across module configurations, see the [Generic Type Glossary](doc/type-glossary.md).

Below is a list of currently implemented core modules shipped as part of the `wombat-core-module` library. Follow the links to each of their dedicated documentation for more information on how to use them.

Asset-type modules define a kind of asset and serve the assets of that type:

| Module                                                                                 | Family                 | Description                                                                                                          |
|----------------------------------------------------------------------------------------|------------------------|----------------------------------------------------------------------------------------------------------------------|
| [`tech.illuin.wombat-module.kubernetes-api`](doc/module/kubernetes-api.md)             | `KUBERNETES_CONTAINER` | Connects to Kubernetes cluster APIs to poll CPU and memory resource metrics.                                         |
| [`tech.illuin.wombat-module.kubernetes-static`](doc/module/kubernetes-static.md)       | `KUBERNETES_CONTAINER` | Models static Kubernetes container workloads using node counts and temporal load scenarios.                          |
| [`tech.illuin.wombat-module.kepler`](doc/module/kepler.md)                             | `KUBERNETES_CONTAINER` | Polls the CPU usage and electric power Kepler measures per container, from Prometheus.                               |
| [`tech.illuin.wombat-module.scaphandre`](doc/module/scaphandre.md)                     | `KUBERNETES_CONTAINER` | Polls the CPU usage and electric power Scaphandre attributes per container, from Prometheus.                         |
| [`tech.illuin.wombat-module.llm-prometheus`](doc/module/llm-prometheus.md)             | `LLM`                  | Queries Prometheus via PromQL for LLM inference telemetry.                                                           |
| [`tech.illuin.wombat-module.llm-static`](doc/module/llm-static.md)                     | `LLM`                  | Models LLM workloads from a yearly request volume per model, shaped by temporal scenarios.                           |
| [`tech.illuin.wombat-module.llm-anthropic`](doc/module/llm-anthropic.md)               | `LLM`                  | Queries the Anthropic Admin usage report on demand for per-model token usage over the evaluated time range.          |
| [`tech.illuin.wombat-module.llm-openrouter`](doc/module/llm-openrouter.md)             | `LLM`                  | Queries the OpenRouter analytics on demand for per-model tokens and requests over the evaluated time range.          |
| [`tech.illuin.wombat-module.llm-openai`](doc/module/llm-openai.md)                     | `LLM`                  | Queries the OpenAI organization usage API on demand for per-model tokens and requests over the evaluated time range. |
| [`tech.illuin.wombat-module.llm-vertexai`](doc/module/llm-vertexai.md)                 | `LLM`                  | Queries Google Cloud Monitoring on demand for the per-model token usage of Vertex AI over the evaluated time range.  |

Family modules define no asset type, and can serve every asset of their family (see [Family Modules](#family-modules)):

| Module                                                                                 | Family                 | Description                                                                                                                                                      |
|----------------------------------------------------------------------------------------|------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [`tech.illuin.wombat-module.kubernetes-metrics`](doc/module/kubernetes-metrics.md)     | `KUBERNETES_CONTAINER` | Resolves the activity of sourced Kubernetes assets from the container metrics in a metric store, and prices Kubernetes assets at the spend their activity carries. |
| [`tech.illuin.wombat-module.llm-openrouter-cost`](doc/module/llm-openrouter-cost.md)   | `LLM`                  | Prices LLM services at the spend their activity carries, or their tokens at the prices of the OpenRouter catalog.                                                |
| [`tech.illuin.wombat-module.llm-metrics`](doc/module/llm-metrics.md)                   | `LLM`                  | Resolves the activity of sourced LLM assets from the request, token and spend metrics in a metric store, and prices LLM assets at the spend their activity carries. |
| [`tech.illuin.wombat-module.boavizta`](doc/module/boavizta.md)                         | `KUBERNETES_CONTAINER` | Estimates multi-criteria impacts (GHG emissions, primary energy, abiotic depletion) of server workloads with [Boavizta](https://github.com/Boavizta/boaviztapi). |
| [`tech.illuin.wombat-module.ecologits`](doc/module/ecologits.md)                       | `LLM`                  | Estimates multi-criteria footprints of LLM inferences with [EcoLogits](https://ecologits.ai/latest/).                                                            |
| [`tech.illuin.wombat-module.models-dev`](doc/module/models-dev.md)                     | `LLM`                  | Lists the labs and models of the [models.dev](https://models.dev) catalog, for users to pick from.                                                               |
| [`tech.illuin.wombat-module.huggingface`](doc/module/huggingface.md)                   | `LLM`                  | Lists the open-weight language models of the main labs on the [Hugging Face Hub](https://huggingface.co), for users to pick from.                                |
| [`tech.illuin.wombat-module.openmodels`](doc/module/openmodels.md)                     | `LLM`                  | Lists the models and inference providers of the [OpenModels](https://openmodels.run) registry, with each provider's prices for them; serves no asset.                         |
| [`tech.illuin.wombat-module.ovhcloud`](doc/module/ovhcloud.md)                         | `KUBERNETES_CONTAINER` | Lists the instance types of the [OVHcloud](https://www.ovhcloud.com) Public Cloud catalog with their specifications, for users to pick from; serves no asset.    |
| [`tech.illuin.wombat-module.scaleway`](doc/module/scaleway.md)                         | `KUBERNETES_CONTAINER` | Lists the instance types of the [Scaleway](https://www.scaleway.com) product catalog with their specifications, for users to pick from; serves no asset.         |

`CoreModules.all()` builds them all: asset-type modules first, then the family modules in the order above.

This is also the order family modules are tried in, e.g. an LLM asset is priced by `llm-openrouter-cost` when it is loaded, by `llm-metrics` otherwise.

#### Family Modules

While `WombatModules` are allowed to declare specific [asset types](doc/concept-definition.md#technical-concepts) and introduce a complete pipeline for resolving activity and making impact estimates, most of the time you will only want an override for a single part of the pipeline, like a `WombatSource`, or a `WombatActivityResolver`.

For instance, if you need to sample LLM service data from a specific database, you will only be concerned about a `WombatSource` implementation.

In such cases, the rest of the pipeline relies on the modules serving the asset's [service family](doc/type-glossary.md#servicefamily) as a whole.

A module's `type()` says what it serves: an `AssetType` it defines, or a `FamilyType` naming a family. For each part of the pipeline, and for a given asset:
* the module of the asset's type is asked first, if it provides that part
* then the family modules of the asset's family, in the order they were registered
* the first component to accept the asset (`AssetProcessor.accept`) serves it ; when none does, the asset is not evaluated for that part

For instance, `kubernetes-api` sources metrics, but relies on `kubernetes-metrics` to read them back and on `boavizta` to estimate their impacts.

Other than that, a family module is a module like any other: it is detected, registered and closed the same way, and its components follow the same [lifecycle](#component-lifecycle).

## How to Use

Following are a few code samples demonstrating basic usage of the `wombat-core` library.

### Custom Core

[Wombat, the application](https://github.com/illuin-tech/wombat), obviously ships with its own `WombatCore` configured from [core-modules](#core-modules) and eventually user-provided [extensions](https://github.com/illuin-tech/wombat#custom-extensions).

But it is also possible to create your own `WombatCore` for use outside the application!

#### The `WombatContextProvider`

First, you will need to implement one critical component: the `WombatContextProvider`.
The role of the `WombatContextProvider` is to inform the `WombatCore` about the systems it needs to monitor and manipulate. The context can expose:

* one or several `Environment`: you can think of an `Environment` as a "complete" application with app containers, db containers, LLM services being used, etc.
* each of these `Environment` can have one or several `Asset` registered in it: an `Asset` is a method of modeling services we need to measure/estimate, for example you can have an `Asset` that will make Wombat observe containers in a given K8S namespace

For instance, the `AssetMonitor`'s job (see [above](#core-principles)) is to ask the `WombatContext` to list the `Asset` it knows about, and for each monitorable asset, it will trigger the corresponding module's `WombatSource` at a regular interval.

[Wombat, the application](https://github.com/illuin-tech/wombat) ships with its own `WombatContextProvider` implementation backed by a database, which could be replicated fairly easily. For the sake of this documentation we'll do simpler than that and compute a static context:

```java
public class MyContextProvider implements WombatContextProvider
{
    @Override
    public WombatContext provide()
    {
        return new ResolvedContext(new Environment("sample", List.of(
            /* Create your assets here (e.g. Kubernetes, LLM), see #core-modules */
        )));
    }
}
```

#### The `WombatMetricPersister`

Next, the other critical component is the `WombatMetricPersister`: this is where sampled data-points go when sources are triggered. `wombat-core` ships with an in-memory [Micrometer-based](https://micrometer.io) implementation which you can use.

As with any other Micrometer setup, the metrics can be plugged into a prometheus or other time-series database of your choice.

```java
/* io.micrometer.core.instrument.MeterRegistry meterRegistry */
WombatMetricPersister metricPersister = new MicrometerMetricPersister(meterRegistry);
```

On the other end of the persistence equation, are the components responsible for reading the data-points:

* `KubernetesMetricResolver` for resolving kubernetes-container related data samples
* `LLMMetricResolver` for resolving LLM services related data samples

Similarly, `wombat-core` ships with in-memory Micrometer-based implementations, while the [Wombat, the application](https://github.com/illuin-tech/wombat) has database-backed implementations.

```java
/* io.micrometer.core.instrument.MeterRegistry meterRegistry */
KubernetesMetricResolver k8sMetricResolver = new MicrometerKubernetesMetricResolver(meterRegistry);
LLMMetricResolver llmMetricResolver = new MicrometerLLMMetricResolver(meterRegistry);
```

#### Now, assemble the `WombatCore`

The `WombatCore` is handed `WombatServices`, the system components made available to modules:
* the `SecretResolver`, for modules to read the credentials their assets reference by key (an API key, a password, etc.)
* the `MetricResolvers`, the read side of the metric store the `WombatMetricPersister` writes to: this is where the `kubernetes-metrics` and `llm-metrics` modules find the activity of sourced assets
* the `TermResolver`, for modules to find how a model or a provider is called in another [vocabulary](#terms-in-components), e.g. Ecologits' name for a model reported by OpenRouter
* the `Settings` of the modules that have some, by the name of their module's type, e.g. the endpoint of a self-hosted BoaviztAPI ; a module given none applies its defaults
* the `VersionHistory`, which keeps [the profiles assets had over time](#profile-history)

`SecretResolver.standard()` reads credentials from the process environment. It only reads variables prefixed with `WOMBAT_ASSET_SECRET_`, so an asset can't reach the other ones: e.g. the key `PROM_PASSWORD` reads `WOMBAT_ASSET_SECRET_PROM_PASSWORD`.

`InMemoryTermResolver` works from the terms the modules list, so you need to feed it once the core is built. Without them, Ecologits recognizes no model, and every LLM service is left out of the impact.

```java
InMemoryTermResolver terms = new InMemoryTermResolver();
WombatServices services = new WombatServices(
    SecretResolver.standard(),
    new MetricResolvers(k8sMetricResolver, llmMetricResolver),
    terms,
    /* Optional: the public APIs apply otherwise; the second argument is an HTTP proxy, e.g. "http://proxy:3128" */
    Map.of(BoaviztaModule.TYPE.name(), new BoaviztaSettings("http://boaviztapi:5000/v1/", null)),
    /* Your own VersionHistory, or null for an InMemoryVersionHistory */
    null
);

/* Every core module; or a selection of them, e.g. List.of(new KubernetesAPIModule(), new KubernetesMetricsModule(), new BoaviztaModule()) */
try (WombatCore core = new WombatCore(contextProvider, services, metricPersister, CoreModules.all())) {
    /* Lists the terms known by the modules, some of them call an external API */
    terms.feed(core.referentials().values());

    /* The evaluator keeps the resolvers it built for each asset, you should reuse it throughout your app ; e.g. make it injectable if applicable */
    AssetEvaluator evaluator = core.createEvaluator();
    
    Instant now = Instant.now();
    TimeRange range = new TimeRange(now.minus(Duration.ofHours(24)), now);
    EvaluationReport report = evaluator.report(range, AssetFilter.none());
    /* The evaluations, and the assets that could not be evaluated with the reason why */
    List<AssetEvaluation> results = report.evaluations();
    List<AssetEvaluationFailure> failures = report.failures();
}
```

Every part of the pipeline comes from a module, the [family modules](#family-modules) included. If neither the module of an asset's type nor a family module provides a given part, the asset is not evaluated for that part.
You will find those in the logs when the `WombatCore` is built, as errors for activity and impacts, and as a simple info for costs.

Both the `AssetMonitor` and the `AssetEvaluator` read the context on every call: assets added to it are picked up without rebuilding anything, and the components of removed assets are discarded.

When an asset's settings change, call `refresh(asset.identity())` on both so that its components are built again (see [component lifecycle](#component-lifecycle)).

### Custom Module

Custom modules enable tracking domain-specific assets, integrating custom activity modeling or even custom impact/cost resolving.

To create a custom module:
1. define the profile of your asset-type, and its settings if it has some
2. implement `WombatModule`
3. provide factories for the relevant components (such as a `WombatActivityResolver`)

If your module brings a methodology for a whole family rather than an asset-type, e.g. another impact estimation for LLMs, return a `FamilyType` from `type()` and declare no profile class. The rest is the same, see the [Ecologits module](module/src/main/java/tech/illuin/wombat/module/ecologits/EcologitsModule.java) for one with its own `Settings`.

A module can also give a short Markdown `description` saying what it is for, with a link to its documentation.

Here is an example of a custom module providing modeled activity data for LLM traffic:

```java
public class MySimulationModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of(
        "com.example", "wombat-module", "my-simulated-llm", ActivityRegime.MODELED, ServiceFamily.LLM
    );

    @Override
    public AssetType type() { return TYPE; }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Models LLM traffic from declared volumes, for forecasts.

            [Module documentation](https://example.com/my-simulated-llm)
            """);
    }

    @Override
    public Optional<Class<? extends Profile>> profileClass() { return Optional.of(MySimulationProfile.class); }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> new MySimulationActivityResolver());
    }
}

public record MySimulationProfile(
    ModelProviderId provider,
    ModelId model,
    Country location,
    long baseTokens
) implements LLMProfile {}

public class MySimulationActivityResolver implements WombatActivityResolver
{
    @Override
    public boolean accept(Asset asset)
    {
        return asset.profile() instanceof MySimulationProfile;
    }

    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<Profile> profiles, Settings settings, TimeRange range, AssetFilter filter)
    {
        String serviceId = identity.id();

        List<ActivityData> activities = new ArrayList<>();
        // Split the target time range into discrete slots matching its requested resolution
        for (TimeRange slot : range.split())
        {
            // The profile the asset declared over this slot
            MySimulationProfile profile = (MySimulationProfile) profiles.at(slot);

            // Diurnal traffic variation (sinusoidal peak during daytime hours)
            int hour = slot.start().atZone(ZoneOffset.UTC).getHour();
            double diurnalFactor = 0.5 + 0.5 * Math.sin(Math.PI * (hour - 8) / 12.0);

            // Random jitter (±10%)
            double jitter = 1.0 + (ThreadLocalRandom.current().nextGaussian() * 0.1);
            long simulatedTokens = (long) (profile.baseTokens() * Math.max(0.1, diurnalFactor * jitter));
            double simulatedRequests = simulatedTokens / 200.0;

            LLMServiceActivity service = new LLMServiceActivity(
                profile.provider(),
                profile.model(),
                profile.location(),
                TokenUsage.of(TokenKind.OUTPUT, simulatedTokens),
                simulatedRequests,
                Money.NONE // What the service cost, when its source reports it
            );

            activities.add(new LLMActivityData(
                ActivityRegime.MODELED,
                slot,
                Map.of(serviceId, service)
            ));
        }

        return Optional.of(new AssetActivity(
            identity,
            activities
        ));
    }
}
```

Once defined, you can register this module in your `WombatCore` as seen [above](#custom-core) or in a Wombat app as documented [here](https://github.com/illuin-tech/wombat#custom-extensions).

#### Component lifecycle

A module never builds its components upfront: each method of `WombatModule` returns a `ProcessorFactory`, which the `AssetMonitor` and `AssetEvaluator` invoke the first time they need a component for it.

**Building a component**

A component is built once per asset identity (`AssetIdentity`) and then kept, until the asset is refreshed with `refresh(asset.identity())` or leaves the context. This goes for the components of family modules as well.

* the factory is handed the asset as it is at that time, along with its type (which a family module's component can keep, e.g. for its regime)
* anything it builds (clients, URLs) remains as it was built, whereas the profile and the settings are handed to the component on each call
* if a factory fails, its exception propagates to the call that needed the component. Nothing is kept, and it is attempted again the next time

**Choosing a component**

* candidates are built one at a time: if the first one rejects the asset (`accept`), it is discarded at once and the next one is built
* the choice is kept along with the component: `accept` isn't asked again on each call, and an asset no candidate accepts stays unserved until it is refreshed or leaves the context
* for that reason, `accept` should depend on the kind of asset (e.g. the class of its settings) rather than on settings an edit may change
* an evaluation resolver shouldn't rely on the profile in `accept` either, as it may change kind from one period to the next. That's what `acceptProfile` is for, it is asked for each profile
* profile-resolvers are built and refreshed with the sources of the `AssetMonitor`, and only asked for assets declaring an `InferableProfile`

**Closing a component**

* if a component implements `AutoCloseable`, it is closed when it is discarded, when its asset is refreshed or leaves the context, and when the `AssetMonitor` or `AssetEvaluator` is closed
* a factory may return the same instance for every asset. In that case it must not implement `AutoCloseable`, since it would be closed along with the first asset to go: release its resources from `WombatModule.close()` instead

**Reading credentials**

A factory shouldn't capture a credential: if the secret is rotated, the component wouldn't see it until the asset is refreshed. Instead:
1. the factory takes a `Secret` from `SecretResolver.requireAsync(key)`, which checks that the key is bound
2. the component reads it with `fetch()` on each use, the call fails if the secret is no longer bound or usable

#### Terms in components

Models and their providers are `Term`s: a key in a `Vocabulary`, written `vocabulary:key` (e.g. `hf:Qwen/Qwen3-32B`), or a bare key in Wombat's own vocabulary (e.g. `anthropic`). You will find more about them in the [type glossary](doc/type-glossary.md#term).

If the names your module uses come from a system of its own, declare that vocabulary through `WombatModule.referential()`. It returns a `ReferentialFactory`, which the core calls once, when it registers the module.
Note that two modules may not declare the same vocabulary, and that `wombat` is reserved.

The `Referential` it builds has:
* a `vocabulary()`
* its `entries()`: the terms it knows, each a [`TermEntry`](doc/type-glossary.md#termentry) with the name and metadata its system gives, if any

A few things to know when writing one:
* building it must stay cheap (e.g. building a client), but `entries()` may call the system: it is up to the caller to cache the result
* it only has the module's settings and the secrets, no asset: if listing the terms requires credentials, take them in the module's own settings, or list the terms statically
* if it implements `AutoCloseable`, it is closed with the core

If you know the terms upfront, an enum implementing `KnownTerm` is better than writing them out:
* each constant gives its term (`MyProvider.aws.term()`), and its name if you override `entry()`
* you can build a static referential out of it (`services -> Referential.of(VOCABULARY, MyProvider.values())`)

As for the other components:
* those producing terms write them in their own vocabulary, e.g. `ModelId.of(VOCABULARY, model)` for the model ids an API reports
* those carrying terms keep them whole: they store, group and compare them as written

## How to build

Building the project requires a Java 21+ JDK, in order to compile it:

```bash
mvn clean compile
```

Run all tests:

```bash
mvn clean test
```

Package it (as a .jar in `target/`):

```bash
mvn clean package
```

To package it without running tests, append `-DskipTests`:

```bash
mvn clean package -DskipTests
```

## License

This project is licensed under the GNU Lesser General Public License v3.0 (LGPL-3.0) ; see the [LICENSE](LICENSE) file for details.

Copyright (c) 2026 Illuin Technology.
