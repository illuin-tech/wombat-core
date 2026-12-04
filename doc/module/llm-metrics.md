# LLM Metrics Module

| Property           | Value                                                       |
|--------------------|-------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.llm-metrics`                     |
| **Kind**           | Family module                                               |
| **Family**         | `LLM`                                                       |
| **Java Class**     | `tech.illuin.wombat.module.llm_metrics.LLMMetricsModule`    |
| **Components**     | `activity-resolver` (`LLMActivityResolver`), `cost-resolver` (`LLMSpendCostResolver`) |

## Description

The **LLM Metrics Module** resolves the activity of LLM assets out of the metrics sourced for them: it aggregates the requests, token counts and spend per model the `AssetMonitor` persisted, from the metric store the host hands the core (`WombatServices.metrics()`).

It defines no asset-type: it serves the assets of the `LLM` family whose own module resolves no activity, typically sourced ones such as [`llm-prometheus`](llm-prometheus.md).

Its cost-resolver prices every asset of the family at the spend its activity carries, whatever module resolved that activity, e.g. [`llm-openrouter`](llm-openrouter.md), which reads it from OpenRouter. A service whose source reports no spend is left out of the cost, with a warning. Currencies are kept apart. It serves the assets no module registered before it prices: [`llm-openrouter-cost`](llm-openrouter-cost.md), when loaded, prices them first.

It has no settings.
