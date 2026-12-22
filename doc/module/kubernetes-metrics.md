# Kubernetes Metrics Module

| Property           | Value                                                                    |
|--------------------|--------------------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.kubernetes-metrics`                           |
| **Kind**           | Family module                                                            |
| **Family**         | `KUBERNETES_CONTAINER`                                                   |
| **Java Class**     | `tech.illuin.wombat.module.kubernetes_metrics.KubernetesMetricsModule`   |
| **Components**     | `activity-resolver` (`KubernetesActivityResolver`), `cost-resolver` (`KubernetesSpendCostResolver`) |

## Description

The **Kubernetes Metrics Module** resolves the activity of Kubernetes assets out of the metrics sourced for them.

It reads what the `AssetMonitor` persisted from the metric store the host hands the core (`WombatServices.metrics()`), and aggregates the CPU usage, shares, locations, measured power and spend of the containers.

It defines no asset-type: it serves the assets of the `KUBERNETES_CONTAINER` family whose own module resolves no activity, typically sourced ones such as [`kubernetes-api`](kubernetes-api.md).

When the asset's source records them:
- **the measured power** (e.g. with [`kepler`](kepler.md)) is the sum of its containers' power parts per slot. Container shares split it as they split the CPU usage
- **the spend** is summed per container and slot

Its cost-resolver prices every asset of the family at that spend, with one service cost per container and currencies kept apart. An asset whose sources report none has no cost, with a warning.

It has no settings.
