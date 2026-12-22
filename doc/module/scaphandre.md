# Scaphandre Module

| Property           | Value                                                                   |
|--------------------|-------------------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.scaphandre`                                  |
| **Family**         | `KUBERNETES_CONTAINER`                                                  |
| **Java Class**     | `tech.illuin.wombat.module.scaphandre.ScaphandreModule`                 |
| **Components**     | `source` (`ScaphandreSource`), `profile-resolver` (`ScaphandreProfileResolver`) |

## Description

The **Scaphandre Module** polls the metrics [Scaphandre](https://github.com/hubblo-org/scaphandre) exports to Prometheus. For each container, it reads the CPU usage and the electric power Scaphandre attributes to its processes, and names the container after kube-state-metrics.

Use this module when:
- Your cluster runs on bare-metal nodes whose CPUs expose RAPL (Intel, or AMD with a kernel above 5.11).
- Scaphandre runs as a DaemonSet with its Kubernetes labels (`scaphandre prometheus --containers`), and a Prometheus server scrapes it and kube-state-metrics.

Scaphandre reads RAPL, which virtual machines expose only through its QEMU exporter on their hypervisor, so it reports no power for managed cloud node pools: use [`kubernetes-api`](kubernetes-api.md) for those.

## How the power is measured

Scaphandre reads each node's power from RAPL: the platform when the node exposes the `psys` zone, otherwise its CPU packages plus their `dram` domains. That power includes what the node draws while idle.

It then gives each process the node's power times the process' share of the node's whole CPU capacity. In other words, a process gets the node's power over its own CPU time. This means that:
- a container's power is active power, in the sense [Kepler](kepler.md) gives it too: the node's power while it runs the container. It holds a share of the node's baseline draw, not only what the container adds to it
- the containers of a node add up to the node's power times its CPU utilisation, not to the node's power

Each poll averages the power and the CPU over the time since the previous poll, with a minimum of one minute. Containers that finished within that time are included, and a container missing from some of Scaphandre's scrapes counts as zero for them.

### What is recorded

Each container's power is recorded as active power. Depending on the node, it covers:
- the platform (`psys`)
- the CPU and the memory (packages and `dram`)
- the CPU alone (packages without `dram`, as on many AMD CPUs)

The CPU usage is Scaphandre's own, so that it matches how the power is shared: the container's share of the node's capacity, times the node's logical CPUs, which kube-state-metrics tells.

### Choosing the `power-mode`

- `reported` is the power Scaphandre attributes to the container's processes
- `with_host_share` (the default) adds, as idle power, a share of what Scaphandre attributes to no container, in proportion to the container's CPU usage among the node's containers

With `with_host_share`, the containers of a node add up to the node's power. What they share is mostly the node's power while its CPU is idle, but also that of the kernel and the processes outside containers (kubelet, container runtime), which Kepler's `with_idle_share` leaves unattributed.

### How far to trust it

Scaphandre attributes power by CPU time, which ignores how different workloads use the CPU: treat the figures as estimates grounded in measurement, not as metered values.

## Configuration Specification

The module registers the asset type `tech.illuin.wombat-module.scaphandre` with a server profile (`ScaphandreServerProfile`), declared by the user or [inferred from Prometheus](#inferred). Its settings are `ScaphandreSettings`.

For cross-cutting data formats such as `Period`, `Lifetime`, `Country` and `SecretKey`, refer to the [Generic Type Glossary](../type-glossary.md).

```yaml
id: "k8s-onprem-cluster" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment (e.g. `production`, `staging`).
settings:
  prometheus-url: "http://prometheus.monitoring:9090" # required - Base HTTP/HTTPS URL of the Prometheus server scraping Scaphandre and kube-state-metrics.
  proxy-url: "http://proxy.corp.internal:8080" # optional (default: null) - HTTP/HTTPS corporate proxy URL if routing through an outbound proxy.
  username: "wombat-agent" # optional (default: null) - Basic authentication username.
  password-key: "secrets.prometheus.password" # required if username is set - Secret resolver key for the Basic auth password.
  namespaces: # optional (default: empty) - Whitelist of Kubernetes namespaces to poll (polls all namespaces if empty or omitted).
    - "payments-api"
    - "payments-worker"
  selector: "cluster=\"onprem-paris\"" # optional (default: null) - Label matchers added to every series selector, to pick one cluster out of a shared Prometheus.
  power-mode: "with_host_share" # optional (default: `with_host_share`) - Power recorded per container: `reported` as Scaphandre attributes it, `with_host_share` with a share of the power it attributes to no container.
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

The `profile.type` property selects how the nodes' hardware is described, and is required. Scaphandre reads no power on virtual machines outside its QEMU exporter, so its nodes are bare servers: there is no cloud instance type.

### `server`

The nodes are bare servers, specified component by component. Its properties are listed in the configuration specification above.

### `inferred`

The nodes are sized after their capacity (logical CPUs, memory), which kube-state-metrics exports to Prometheus (`kube_node_status_capacity`), as kubernetes-api sizes nodes of no known instance type.

This is done on each heartbeat of the polling `period`, right before the cluster is sampled. The result is a `server` profile, with `node-count` the number of nodes of the most common kind.

A few things to note:
- when nodes differ, the most common kind is profiled
- Scaphandre tells nothing of the processor model, and disks are unknown, so the impact model's defaults are assumed
- nodes of a known cloud instance type (e.g. AWS `*.metal`) are sized after their capacity too, since Scaphandre reads RAPL
- what the inference assumes is reported as warnings on the evaluation

```yaml
id: "k8s-onprem-inferred" # required - Unique identifier for the monitored asset.
environment-id: "production" # required - Identifier of the target environment.
settings:
  prometheus-url: "http://prometheus.monitoring:9090" # required - Base HTTP/HTTPS URL of the Prometheus server scraping Scaphandre and kube-state-metrics.
profile: # required (`type: inferred` to infer it) - Server hardware profile configuration.
  type: "inferred" # required - Selects the inference from Prometheus.
  location: "FRA" # optional (default: the world) - ISO 3166-1 alpha-3 (or alpha-2) country code.
  lifespan: "5y" # optional (default: `5y`) - Expected operational lifespan of server hardware.
```

## Basic Setup

A cluster of Intel servers scraped by an in-cluster Prometheus, each container also given its share of the power Scaphandre attributes to no container.

```yaml
id: "k8s-onprem-intel"
environment-id: "production"
settings:
  prometheus-url: "http://prometheus.monitoring:9090"
  power-mode: "with_host_share"
profile:
  type: "server"
  location: "FRA"
  lifespan: "5y"
  cpu:
    units: 2
    core-units: 24
    name: "Intel Xeon Gold 6342"
  ram:
    units: 8
    capacity: 32
```

## Prerequisites

- **Scaphandre**: v1.0 or later, as a DaemonSet with its Kubernetes labels: `scaphandre prometheus --containers`, which needs to read the host's `/proc` and to list pods (its Helm chart does both). The module reads:
  - `scaph_process_power_consumption_microwatts` and `scaph_process_cpu_usage_percentage`, labelled with `container_id` and `kubernetes_node_name`;
  - `scaph_host_power_microwatts`, `scaph_host_energy_microjoules` and `scaph_domain_power_microwatts`.
- **kube-state-metrics** (required): scraped by the same Prometheus, with its `pods` and `nodes` resources. The module reads:
  - `kube_pod_container_info` for the names of the containers, since Scaphandre labels processes with their container's ID only. A process whose container ID matches no container is left out
  - `kube_node_status_capacity` for the nodes' logical CPUs
- **Prometheus**: scrapes the Scaphandre DaemonSet, e.g. through the chart's ServiceMonitor (`serviceMonitor.enabled: true`), keeping the scrape's `instance` label per node. With Prometheus 3, set `fallback_scrape_protocol: PrometheusText0.0.4` in the scrape configuration: Scaphandre's endpoint sends no `Content-Type`, which is refused otherwise.
- **Several clusters in one Prometheus**: give each asset a `selector` matching the label your Prometheus adds per cluster, usually an external label or a relabeled `cluster` label.
