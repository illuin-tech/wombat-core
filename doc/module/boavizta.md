# Boavizta Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.boavizta`                           |
| **Kind**           | Family module                                                  |
| **Family**         | `KUBERNETES_CONTAINER`                                         |
| **Java Class**     | `tech.illuin.wombat.module.boavizta.BoaviztaModule`            |
| **Components**     | `impact-resolver` (`BoaviztaEvaluationResolver`), `referential`               |
| **Vocabulary**     | `boavizta`: the cloud providers and instance types the BoaviztAPI takes, see [Vocabulary](#vocabulary) |

## Description

The **Boavizta Module** estimates the multi-criteria environmental impacts (GHG emissions, primary energy, abiotic depletion) of server and container workloads with the [BoaviztAPI](https://github.com/Boavizta/boaviztapi).

It defines no asset-type: it can serve every asset of the `KUBERNETES_CONTAINER` family whose profile is a server profile (`ServerProfile`), unless the asset's own module brings an impact-resolver that accepts it.

For a cloud server, Boavizta is sent the key of its provider and instance type, which are [terms](../type-glossary.md#term): `boavizta:aws` is sent as `aws`. A provider Boavizta does not know fails the asset's evaluation, saying so.

## Vocabulary

The referential lists the cloud providers Boavizta takes, named, and the instance types the API lists for each of them. An instance type's metadata:

| Key | Type | Value |
|---|---|---|
| `provider` | `term` | its cloud provider, e.g. `boavizta:aws` |

## Settings

The module calls the public BoaviztAPI unless given settings (`BoaviztaSettings`), e.g. to reach a self-hosted instance.

```yaml
uri: "https://api.boavizta.org/v1/" # required - Base URI of the BoaviztAPI, version included.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```

## What Wombat derives

The BoaviztAPI gives the impacts of a whole server. Wombat derives the figures it reports from them:

- **Prorated to the time range.** The module asks for the impacts of the server's whole lifespan, then prorates them to the time range, by the range's duration over the lifespan.
- **Rebalanced across services.** Each service gets the cluster's impacts times its share of the cluster's CPU usage, and the asset gets the sum over the services it shows. When an asset has a single service, its share is 1 and nothing is rebalanced.
- **Energy derived from the average power.** The BoaviztAPI has no energy criterion. The module computes the use-phase energy as the average power times the range's duration times the use time ratio, all three from the verbose response. The embedded energy is 0.

## Measured power

When the activity carries a power measured for the asset, e.g. by [`kepler`](kepler.md), and the asset runs on bare servers:
- the module sends it to the BoaviztAPI as `avg_power`, with a use time ratio of 1, instead of the CPU load: the use-phase impacts are that power over the range at the location's electricity mix;
- the embedded impacts are still a server's times the servers the CPU usage needs, but the use phase is not multiplied by them, the measured power being all the servers' together;
- the energy is the measured power times the range's duration;
- each service's impact shows its share of the measured power.

The power is what the source measured: active power only, or with idle power, and only the components it covers (see the source's documentation). When some of it covers the CPU, memory or GPUs rather than the whole server, the evaluation warns that the use phase leaves out the rest of the server (disks, fans, power supply). For cloud instances, the measured power is not used, and the evaluation warns about it: the BoaviztAPI's cloud route ignores the usage location when given a measured power.

The BoaviztAPI's own warnings, and its min and max values, are not passed on.
