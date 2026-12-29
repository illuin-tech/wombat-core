# Kubernetes API Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.kubernetes-api`                     |
| **Family**         | `KUBERNETES_CONTAINER`                                         |
| **Java Class**     | `tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule` |
| **Components**     | `source` (`KubernetesAPISource`), `profile-resolver` (`KubernetesProfileResolver`) |
| **Vocabulary**     | None: passes on the [terms](../type-glossary.md#term) users write |

## Description

The **Kubernetes API Module** connects directly to Kubernetes cluster APIs, via standard kubeconfig configurations or the ServiceAccount of Wombat's own pod, to collect live CPU and memory metrics from running pods.

Use this module when:
- You have live Kubernetes clusters (on-premises or managed cloud providers like AWS EKS, Google GKE, Azure AKS, OVHcloud, or Scaleway).
- You want automated, scheduled telemetry ingestion into Wombat's metric store without needing intermediary metric scrapers.
- You need fine-grained namespace scoping (a whitelist of namespaces per cluster) or multi-cluster telemetry aggregation.

## Configuration Specification

The module registers the asset type `tech.illuin.wombat-module.kubernetes-api` with an associated server profile (`KubernetesAPIServerProfile`), declared by the user or [inferred from the cluster](#inferred). Its settings are `KubernetesAPISettings`.

For cross-cutting data formats such as `Period`, `Duration`, `Lifetime`, `Country`, `ServerProviderId`, `CloudInstanceId` and `SecretKey`, refer to the [Generic Type Glossary](../type-glossary.md).

`auth` selects how the cluster's API is reached:
- `kubeconfig`: with a [kubeconfig](#kubeconfig) held by a secret
- `service-account`: with the [ServiceAccount](#service-account) of Wombat's own pod

```yaml
id: "k8s-prod-cluster-01" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment (e.g. `production`, `staging`).
settings:
  auth: # required - How the cluster's API is reached.
    type: "kubeconfig" # required - Auth type: `kubeconfig`, or `service-account` (see Service account).
    key: "secrets.kubernetes.prod" # required - Secret holding the kubeconfig contents, resolved by the configured secret resolver.
    context: "prod-cluster-ctx" # optional (default: active context) - Kubeconfig context name to target.
  namespaces: # optional (default: empty) - Whitelist of Kubernetes namespaces to poll (polls all namespaces if empty or omitted).
    - "payments-api"
    - "payments-worker"
  read-timeout: "PT10S" # optional (default: client default) - HTTP read timeout for Kubernetes API requests.
  period: "5m" # optional (default: monitor default) - Polling interval for metric sampling (e.g. `30s`, `1m`, `5m`, `1h`).
profile: # required (`type: inferred` to infer it from the cluster) - Server hardware profile configuration, a cloud instance type, a bare server specification or an inferred one (see Profile Types).
  type: "cloud" # optional (default: `cloud`) - Profile type: `cloud` for a provider's instance type, `server` for a bare server specification, `inferred` to read it from the cluster.
  provider: "aws" # required - Infrastructure provider, a `ServerProviderId` term (Boavizta knows `aws`, `azure`, `gcp`, `ovhcloud`, `scaleway`).
  instance-type: "m5.2xlarge" # required - Machine or virtual instance specification, a `CloudInstanceId` term (e.g. `m5.xlarge`, `n2-standard-4`).
  location: "FRA" # required - ISO 3166-1 alpha-3 (or alpha-2) country code (e.g. `FRA`, `USA`, `DEU`).
  lifespan: "5y" # required - Expected operational lifespan of server hardware (e.g. `5y`, `60m`, `1825d`).
  node-count: 3 # optional (default: `1`) - Number of identical nodes.
```

### Kubeconfig

The secret referenced by `auth.key` must resolve to the full YAML content of a kubeconfig. A few things to note:
- it is parsed in memory, with no file behind it, so certificates and keys must be inlined (`certificate-authority-data`, `client-certificate-data`, `client-key-data`): relative file references have nothing to resolve against
- it is read again on every poll and every profile inference, so a rotated kubeconfig is used from the next one on
- if it cannot be used, polls and inferences fail until it is fixed

### Namespaces

If you leave the `namespaces` whitelist empty, pod metrics are listed cluster-wide. The kubeconfig then needs cluster-scoped read access to `pods.metrics.k8s.io`, and the namespace of its context is not used.

If your kubeconfig is restricted to some namespaces, list them in `namespaces`. When the metrics of one of them cannot be listed, e.g. because the kubeconfig cannot read it, it is skipped with a warning and the others are still polled.

### Service account

If Wombat runs in the cluster it polls, e.g. as a [worker](https://github.com/illuin-tech/wombat/blob/master/doc/distributed.md) next to the workloads, you can use a `service-account` auth instead of a kubeconfig.

The asset is then polled with the ServiceAccount of Wombat's pod. You don't need any kubeconfig secret, and there is nothing to rotate: the token Kubernetes mounts is read again on every request.

```yaml
id: "k8s-local-cluster" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment.
settings:
  auth: # required - How the cluster's API is reached.
    type: "service-account" # required - Polls the cluster Wombat runs in, with its pod's ServiceAccount: no other property.
  namespaces: # optional (default: empty) - Whitelist of Kubernetes namespaces to poll (polls all namespaces if empty or omitted).
    - "payments-api"
profile: # required (`type: inferred` to infer it from the cluster) - Server hardware profile configuration.
  provider: "aws" # required - Infrastructure provider.
  instance-type: "m5.2xlarge" # required - Machine or virtual instance specification.
  location: "FRA" # required - ISO 3166-1 alpha-3 (or alpha-2) country code.
  lifespan: "5y" # required - Expected operational lifespan of server hardware.
```

A few things to note:
- the API server, token and CA come from what Kubernetes sets in every pod (`KUBERNETES_SERVICE_HOST`, `KUBERNETES_SERVICE_PORT`, `/var/run/secrets/kubernetes.io/serviceaccount`). A kubeconfig or `KUBERNETES_*` client settings in Wombat's environment are ignored
- outside a pod, or with `automountServiceAccountToken: false`, the asset's source fails to start
- the ServiceAccount needs the access a kubeconfig would: `list` on `pods.metrics.k8s.io`, through a ClusterRole for an empty `namespaces` whitelist, or a Role in each listed namespace. If the profile is inferred, it also needs the access listed in [Inferred](#inferred)
- all the `service-account` assets of an instance poll the same cluster, each with its own `namespaces` whitelist, e.g. one asset per namespace

## Profile Types

The `profile` is required, and its `type` selects how the nodes' hardware is described: `cloud` (when you don't set any), `server` or `inferred`.

### `cloud`

The nodes are instances of a cloud provider's catalog: `provider` and `instance-type` identify them in the Boavizta dataset, which supplies their hardware and vCPU count. Its properties are listed in the configuration specification above.

### `server`

The nodes are bare servers, specified component by component: on-premises machines, or providers and instance types the Boavizta dataset does not cover. Their impacts come from Boavizta's server endpoint.

```yaml
id: "k8s-onprem-cluster" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment.
settings:
  auth: # required - How the cluster's API is reached.
    type: "kubeconfig" # required - Auth type.
    key: "secrets.kubernetes.onprem" # required - Secret holding the kubeconfig contents.
profile: # required - Server hardware profile configuration.
  type: "server" # required - Selects the bare server specification.
  location: "FRA" # required - ISO 3166-1 alpha-3 (or alpha-2) country code.
  lifespan: "5y" # required - Expected operational lifespan of server hardware.
  node-count: 3 # optional (default: `1`) - Number of identical nodes.
  cpu: # required - Processors of a node.
    units: 2 # required - Number of processors.
    core-units: 24 # required - Number of cores per processor.
    threads-per-core: 2 # optional (default: 2) - Hardware threads per core.
    name: "Intel Xeon Gold 6342" # optional (default: Boavizta's default) - Processor model.
  ram: # required - Memory of a node.
    units: 8 # required - Number of memory modules.
    capacity: 32 # required - Capacity of a module, in GB.
  ssd: # optional (default: Boavizta's default, one 1 TB SSD) - SSDs of a node.
    units: 2 # required - Number of disks.
    capacity: 960 # required - Capacity of a disk, in GB.
  hdd: # optional (default: none) - HDDs of a node.
    units: 1 # required - Number of disks.
    capacity: 4000 # required - Capacity of a disk, in GB.
  gpu: # optional (default: none) - GPUs of a node.
    units: 1 # required - Number of GPUs.
    name: "NVIDIA A100" # optional (default: Boavizta's default) - GPU model.
```

A node's vCPU count, against which the measured CPU usage is set, is `units` × `core-units` × `threads-per-core`: 96 in the example above.

### `inferred`

The nodes' hardware is read from the cluster, through the asset's kubeconfig (or its pod's [ServiceAccount](#service-account)). This is done on each heartbeat of the polling `period`, right before the cluster is sampled.

`type: inferred` is enough: you can still set `location` and `lifespan`, which win over the inferred or default ones.

Without a `location`, the country is read from the nodes' cloud region (`topology.kubernetes.io/region`, e.g. `eu-west-3`, `europe-west9`, `francecentral`, `fr-par` or `GRA7` for AWS, Google Cloud, Azure, Scaleway and OVHcloud), the most common one when they span several. Region names are per provider: a node's region is looked up among its provider's (told as for the [provider](#inferred) of the profile), or among every provider's when it is unknown, as long as they agree on the country. Only when no node tells a known region is the world average assumed, with a warning: the use-phase impacts depend on the electricity mix of the country, which the world average can miss by a large factor, so set `location` for clusters off the cloud.

```yaml
id: "k8s-prod-cluster-01" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment.
settings:
  auth: # required - How the cluster's API is reached.
    type: "kubeconfig" # required - Auth type.
    key: "secrets.kubernetes.prod" # required - Secret holding the kubeconfig contents.
profile: # required - With `type: inferred` and no other property, the whole profile is inferred.
  type: "inferred" # required - Selects the inferred profile.
  location: "FRA" # optional (default: the country of the nodes' cloud region, else `XXX`, the world average) - ISO 3166-1 alpha-3 (or alpha-2) country code.
  lifespan: "5y" # optional (default: `5y`) - Expected operational lifespan of server hardware.
```

The profile is read from the first of these sources the kubeconfig can read:

| Order | Source                                                          | Profile                                                                                                                                               | Needs                                                  |
|-------|-----------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------|
| 1     | The nodes                                                       | `cloud`, of the nodes' provider and instance type; `server` of their capacity when the provider is unknown                                             | `get`, `list` on `nodes` (cluster-wide)                 |
| 2     | The resource quotas of the polled namespaces                    | `server` of the quotas' total CPU and memory, requests before limits; skipped when all namespaces are polled, or a namespace has no CPU quota          | `list` on `resourcequotas` in the polled namespaces     |
| 3     | The containers of the running pods of the polled namespaces     | `server` of the pods' total requests, or else limits, counted as Kubernetes does (sidecars, init containers, overhead)                                 | `list` on `pods` in the polled namespaces              |

#### Permissions

All of these permissions are read-only.

The built-in `view` ClusterRole, bound in the polled namespaces, covers the quotas and the containers. Reading the nodes needs a ClusterRole of its own:

```yaml
apiVersion: rbac.authorization.k8s.io/v1
kind: ClusterRole
metadata:
  name: wombat-node-reader
rules:
  - apiGroups: [""]
    resources: ["nodes"]
    verbs: ["get", "list"]
---
apiVersion: rbac.authorization.k8s.io/v1
kind: ClusterRoleBinding
metadata:
  name: wombat-node-reader
roleRef:
  apiGroup: rbac.authorization.k8s.io
  kind: ClusterRole
  name: wombat-node-reader
subjects:
  - kind: ServiceAccount
    name: wombat # the identity of the asset's kubeconfig
    namespace: wombat
```

#### Provider and instance type

The provider is read from the first of these that tells it:
1. the nodes' `spec.providerID` (`aws://`, `gce://`, `azure://`, `scaleway://`)
2. provider-specific node labels (EKS, GKE, AKS, OVHcloud, Scaleway)
3. the host name of a managed API server (`*.eks.amazonaws.com`, `*.azmk8s.io`, `*.gke.goog`, `*.k8s.ovh.net`, `*.scw.cloud`)

If none of them does, you will get a `server` profile, never a `cloud` one.

The instance type is read from the `node.kubernetes.io/instance-type` label. When there are several kinds of nodes, the most common one is used, and `node-count` is the number of nodes of that kind.

#### Quotas and containers

Quotas and containers size a slice of the cluster rather than its nodes, so the profile is a single server of that size:
- when they set CPU but no memory, 4 GiB per core is assumed
- disks are unknown, so Boavizta's default (one 1 TB SSD) applies

#### What you will see on the impact

Each evaluation tells:
- where its profile comes from (`profileOrigin`): `DECLARED` for a declared profile, otherwise one of this module's `KubernetesProfileOrigin` (`NODES`, `RESOURCE_QUOTAS`, `CONTAINER_REQUESTS` or `CONTAINER_LIMITS`), with its label and description
- what the inference had to assume (`warnings`)

Both are shown on the impact dashboard.

The inferred profile is submitted to the host's history, which keeps those that change. This way, each period is evaluated with the hardware inferred at that time, rather than with the cluster as it is now.

#### When the profile can't be inferred

If no source can be read, the logs give the reason for each of them, e.g. `Cannot infer the server profile: nodes unreadable (forbidden to list nodes); no CPU quota in namespace payments; pods unreadable (forbidden to list pods)`.

As long as no profile was inferred, the asset is left out of the evaluation. The impact API lists such assets in its `status.metadata.failures`.

#### Distributed setups

With the Wombat app, the aggregator has no kubeconfig: a worker infers the profile of the clusters it polls, on its own heartbeat, and sends it to the aggregator, which records it and evaluates them with it.

If you run your own host and it evaluates an asset it can't reach, without any recording of it, you will need to declare its profile.

## Basic Setup

A minimal configuration monitoring a single local or standard Kubernetes cluster, polling all namespaces every 5 minutes.

```yaml
id: "k8s-prod-cluster-01"
environment-id: "production"
settings:
  auth:
    type: "kubeconfig"
    key: "secrets.kubernetes.prod"
  period: "5m"
profile:
  provider: "aws"
  instance-type: "m5.2xlarge"
  location: "FRA"
  lifespan: "5y"
```

You can also have the nodes' hardware [inferred from the cluster](#inferred), by default in the country of its nodes' cloud region (else the world average) and over 5 years:

```yaml
id: "k8s-prod-cluster-01"
environment-id: "production"
settings:
  auth:
    type: "kubeconfig"
    key: "secrets.kubernetes.prod"
  period: "5m"

profile: # required - `type: inferred` alone infers all of it from the cluster.
  type: "inferred"
```

## Advanced Setup

### Multi-Cluster & Heterogeneous Cloud Infrastructure

In complex enterprise architectures, services often run across multiple distinct Kubernetes clusters spanning different cloud providers, environments, and geographical regions. A single shared `kubeconfig` bundle can contain contexts for different clusters.

The scenario below demonstrates:
1. **Frontend / API Cluster on AWS EKS** (`FRA`): Scoped strictly to the `payments-api` namespace (`namespaces` whitelist) with 1-minute polling and custom timeout.
2. **Data Processing Cluster on GCP GKE** (`DEU`): Monitored across all namespaces with a 15-second read timeout and 2-minute polling.

```yaml
---
# Asset 1: AWS EKS Payments Service Cluster
id: "k8s-aws-fra-payments"
environment-id: "production-eu"
settings:
  auth:
    type: "kubeconfig"
    key: "secrets.kubernetes.enterprise"
    context: "arn:aws:eks:eu-west-3:123456789012:cluster/prod-fra-payments"
  namespaces:
    - "payments-api"
  read-timeout: "PT10S"
  period: "1m"
profile:
  provider: "aws"
  instance-type: "c5.2xlarge"
  location: "FRA"
  lifespan: "4y"

---

# Asset 2: GCP GKE Analytics & Batch Cluster
id: "k8s-gcp-deu-analytics"
environment-id: "production-eu"
settings:
  auth:
    type: "kubeconfig"
    key: "secrets.kubernetes.enterprise"
    context: "gke_enterprise-analytics_europe-west3_prod-batch-cluster"
  read-timeout: "PT15S"
  period: "2m"
profile:
  provider: "gcp"
  instance-type: "n2-highcpu-16"
  location: "DEU"
  lifespan: "5y"
```
