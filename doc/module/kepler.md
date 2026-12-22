# Kepler Module

| Property           | Value                                                |
|--------------------|------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.kepler`                   |
| **Family**         | `KUBERNETES_CONTAINER`                               |
| **Java Class**     | `tech.illuin.wombat.module.kepler.KeplerModule`      |
| **Components**     | `source` (`KeplerSource`), `profile-resolver` (`KeplerProfileResolver`) |

## Description

The **Kepler Module** polls the metrics [Kepler](https://github.com/sustainable-computing-io/kepler) exports to Prometheus. For each container, it reads the CPU usage and the electric power Kepler measured on its node.

Use this module when:
- Your cluster runs on bare-metal nodes whose CPUs expose energy meters (Intel or AMD RAPL, or hwmon).
- Kepler runs as a DaemonSet (v0.10 or later) and a Prometheus server scrapes it.

Kepler reads hardware meters, which virtual machines don't expose, so it reports no power for managed cloud node pools: use [`kubernetes-api`](kubernetes-api.md) for those.

## How the power is measured

Kepler reads each node's energy per zone (`package`, `core`, `uncore`, `dram`, `psys`) and splits it in two, by time:
- **active power** is the node's power over the time its CPU is busy. It is attributed to each process, container and pod in proportion to its share of that CPU time
- **idle power** is the node's power over the time its CPU is idle, which Kepler leaves unattributed

Both hold a share of the node's baseline draw: a container's active power is the node's power over the container's CPU time, not only what the container adds to it.

Each poll averages the power and the CPU over the time since the previous poll, with a minimum of one minute. Containers that finished within that time are included.

### What is recorded

The power recorded for each container is split into parts, each with the hardware it covers and whether it is active or idle power:
- the zones listed in `zones` map to components: `package`, `core` and `uncore` to the CPU, `dram` to the memory, and `psys` to the whole platform
- the GPU part is the GPU power Kepler attributes to the container, when its GPU meter is on (`kepler_container_gpu_joules_total`). There is none if `zones` lists `psys`, whose power holds the GPUs'

### Choosing the `power-mode`

- `reported` (the default) is the power Kepler attributes to the container, i.e. active parts only
- `with_idle_share` adds a share of its node's idle power per component, in proportion to its CPU usage among the node's containers. That is what a load-based model such as Boavizta's counts

If you use `with_idle_share`, note that:
- processes outside containers (kubelet, the container runtime) get no share, so on a lightly loaded node a busy container carries most of the idle power
- the active power of these processes stays unattributed, so the containers of a node add up to less than its power, unlike [Scaphandre](scaphandre.md)'s `with_host_share`
- GPU idle power is not shared

### Choosing the `zones`

Zones overlap, and how much depends on the CPU model. You should list some that don't:
- `package` and `dram` on most Intel servers (the default)
- `package` alone where there is no `dram` zone (many AMD CPUs)
- `psys` alone where the nodes expose it

An asset listing zones of the same reading is rejected: `psys` with any other zone, or `package` with `core` or `uncore`.

### How far to trust it

Kepler attributes power by CPU time, which ignores how different workloads use the CPU, and it publishes no accuracy figures: treat the figures as estimates grounded in measurement, not as metered values.

Also, the RAPL zones cover the CPU and memory, and the GPU meter the GPUs, but nothing covers the power supply, fans, disks or network cards.

## Configuration Specification

The module registers the asset type `tech.illuin.wombat-module.kepler` with a server profile (`KeplerServerProfile`), declared by the user or [inferred from Prometheus](#inferred). Its settings are `KeplerSettings`.

For cross-cutting data formats such as `Period`, `Lifetime`, `Country` and `SecretKey`, refer to the [Generic Type Glossary](../type-glossary.md).

```yaml
id: "k8s-onprem-cluster" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment (e.g. `production`, `staging`).
settings:
  prometheus-url: "http://prometheus.monitoring:9090" # required - Base HTTP/HTTPS URL of the Prometheus server scraping Kepler.
  proxy-url: "http://proxy.corp.internal:8080" # optional (default: null) - HTTP/HTTPS corporate proxy URL if routing through an outbound proxy.
  username: "wombat-agent" # optional (default: null) - Basic authentication username.
  password-key: "secrets.prometheus.password" # required if username is set - Secret resolver key for the Basic auth password.
  namespaces: # optional (default: empty) - Whitelist of Kubernetes namespaces to poll (polls all namespaces if empty or omitted).
    - "payments-api"
    - "payments-worker"
  selector: "cluster=\"onprem-paris\"" # optional (default: null) - Label matchers added to every series selector, to pick one cluster out of a shared Prometheus.
  zones: # optional (default: `package` and `dram`) - RAPL zones to read (`package`, `core`, `uncore`, `dram`, `psys`), which must not overlap.
    - "package"
    - "dram"
  power-mode: "reported" # optional (default: `reported`) - Power recorded per container: `reported` as Kepler attributes it, `with_idle_share` with a share of its node's idle power.
  period: "5m" # optional (default: monitor default) - Polling interval for metric sampling (e.g. `1m`, `5m`, `15m`).
profile: # required (`type: inferred` to infer it from Prometheus) - Hardware of the cluster's nodes, a bare server specification or an inferred one (see Profile Types).
  type: "server" # required - Profile type: `server` for a bare server specification, `inferred` to read it from Prometheus.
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

## Profile Types

The `profile.type` property selects how the nodes' hardware is described, and is required. Kepler reads no power on virtual machines, so its nodes are bare servers: there is no cloud instance type.

### `server`

The nodes are bare servers, specified component by component. Its properties are listed in the configuration specification above.

### `inferred`

The nodes' hardware is read from the Prometheus server the asset is polled from:
1. their capacity (logical CPUs, memory) from kube-state-metrics (`kube_node_status_capacity`), sized as kubernetes-api sizes nodes of no known instance type;
2. their processors from Kepler (`kepler_node_cpu_info`, i.e. `/proc/cpuinfo`): model, sockets, cores per socket and threads per core, the model cleaned up to Boavizta's naming (e.g. `Intel(R) Xeon(R) Gold 6342 CPU @ 2.80GHz` to `Intel Xeon Gold 6342`);
3. their GPUs from Kepler (`kepler_node_gpu_info`), when its GPU meter is on.

This is done on each heartbeat of the polling `period`, right before the cluster is sampled. The result is a `server` profile, with `node-count` the number of nodes of the most common kind.

A few things to note:
- without kube-state-metrics, nodes are sized after the processors Kepler reads, with 4 GiB of memory per logical CPU assumed
- when nodes differ, the most common kind is profiled
- disks are unknown, so the impact model's defaults are assumed
- nodes of a known cloud instance type (e.g. AWS `*.metal`) are sized after their capacity too, since Kepler reads hardware energy meters
- what the inference assumes is reported as warnings on the evaluation

```yaml
id: "k8s-onprem-inferred" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment.
settings:
  prometheus-url: "http://prometheus.monitoring:9090" # required - Base HTTP/HTTPS URL of the Prometheus server scraping Kepler.
profile: # required (`type: inferred` to infer it) - Server hardware profile configuration.
  type: "inferred" # required - Selects the inference from Prometheus.
  location: "FRA" # optional (default: the world) - ISO 3166-1 alpha-3 (or alpha-2) country code.
  lifespan: "5y" # optional (default: `5y`) - Expected operational lifespan of server hardware.
```

## Basic Setup

A cluster of AMD servers with no `dram` zone, scraped by an in-cluster Prometheus.

```yaml
id: "k8s-onprem-amd"
environment-id: "production"
settings:
  prometheus-url: "http://prometheus.monitoring:9090"
  zones:
    - "package"
profile:
  type: "server"
  location: "FRA"
  lifespan: "5y"
  cpu:
    units: 2
    core-units: 32
    name: "AMD EPYC 7543"
  ram:
    units: 16
    capacity: 32
```

## Prerequisites

- **Kepler**: v0.10 or later. Install it with its Helm chart (`oci://quay.io/sustainable_computing_io/charts/kepler`) or the Kepler Operator, with the `container` and `pod` metric levels exported (the default).
- **Prometheus**: scrapes the Kepler DaemonSet, e.g. through the chart's ServiceMonitor (`serviceMonitor.enabled: true`). The module reads:
  - `kepler_container_cpu_joules_total`;
  - `kepler_container_cpu_seconds_total`;
  - `kepler_pod_cpu_joules_total`;
  - `kepler_node_cpu_idle_joules_total`;
  - `kepler_container_gpu_joules_total`, when Kepler's GPU meter is on;
  - for an `inferred` profile, `kepler_node_cpu_info`, and `kepler_node_gpu_info` when Kepler's GPU meter is on.
- **kube-state-metrics** (optional): scraped by the same Prometheus, as in kube-prometheus-stack, it gives an `inferred` profile the nodes' memory (`kube_node_status_capacity`).
- **Several clusters in one Prometheus**: give each asset a `selector` matching the label your Prometheus adds per cluster, usually an external label or a relabeled `cluster` label.
