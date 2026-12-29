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

## Embedded and use-phase impacts

Each criterion is reported in two parts:

- **Embedded impacts** (`embedded`): manufacturing the hardware. They are a fixed amount per server, spread over its lifespan: a time range gets its share of them whatever the load, so a longer lifespan lowers them.
- **Use-phase impacts** (`use`): the electricity the server draws while it runs, times the factors of the electricity mix where it runs. They grow with the load (or with the measured power, see [Measured power](#measured-power)) and depend heavily on the location: the same server can emit several times more in one country than in another, which is why the [location](#location) matters.

The energy (kWh) is a use-phase figure only: its embedded part is 0.

## Vocabulary

The referential lists the cloud providers Boavizta takes, named, and the instance types the API lists for each of them. An instance type's metadata:

| Key | Type | Value |
|---|---|---|
| `provider-id` | `term` | its cloud provider, e.g. `boavizta:aws` |

## Settings

The module calls the public BoaviztAPI unless given settings (`BoaviztaSettings`), e.g. to reach a self-hosted instance.

```yaml
uri: "https://api.boavizta.org/v1/" # required - Base URI of the BoaviztAPI, version included.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
default-location: "EEE" # optional (default: `XXX`, the world average) - Location assumed for the servers located in the world, see [Location](#location).
```

## What Wombat derives

The BoaviztAPI gives the impacts of a whole server. Wombat derives the figures it reports from them:

- **Prorated to the time range**: the module asks for the impacts over the server's whole lifespan, then prorates them by the range's duration over that lifespan.
- **Load from the CPU usage**: the CPU usage Kubernetes reports, in nanocores (billionths of a CPU), is turned into CPUs used; one Kubernetes CPU is one vCPU, i.e. one hardware thread. The load sent to the BoaviztAPI is the CPUs used over a node's vCPUs, and a usage above one node's vCPUs spreads over as many nodes as it needs, all full but the last. A cloud instance's vCPUs are its provider's choice rather than a count of physical cores; a bare server's are its processors × cores × threads per core (2 unless declared). The load only drives the use phase: the BoaviztAPI allocates the platform's embedded impacts to a cloud instance component by component, the CPU by its share of the vCPUs, the memory by its share of the memory and the disks by its storage, so instances of the same vCPU count can differ widely (`c5.xlarge`, `m5.xlarge` and `r5.xlarge` all have 4 vCPUs but get 39, 48 and 79 kgCO2eq embedded).
- **Rebalanced across services**: each service gets the cluster's impacts times its share of the cluster's CPU usage, and the asset gets the sum of the services it shows. If an asset has a single service, its share is 1 and nothing is rebalanced.
- **Energy derived from the average power**: the BoaviztAPI has no energy criterion, so the use-phase energy is the average power times the range's duration times the use time ratio, all three from the verbose response. The embedded energy is 0.

The BoaviztAPI's own warnings, and its min and max values, are not passed on.

## Measured power

Some sources measure the power of the asset, e.g. [`kepler`](kepler.md). If the asset runs on bare servers, that power is used instead of the CPU load:
- the module sends it to the BoaviztAPI as `avg_power`, with a use time ratio of 1: the use-phase impacts are that power over the range, at the location's electricity mix
- the embedded impacts are still those of a server times the number of servers the CPU usage needs. The use phase isn't multiplied, since the measured power is that of all the servers together
- the energy is the measured power times the range's duration
- each service's impact shows its share of the measured power

The power is what the source measured: with or without idle power, and only for the components it covers (see the source's documentation).
If some of it covers the CPU, memory or GPUs rather than the whole server, the evaluation warns that the use phase leaves out the rest of the server (disks, fans, power supply).

For cloud instances, the measured power is not used, and the evaluation warns about it: the BoaviztAPI's cloud route ignores the usage location when given a measured power.

## Location

The use-phase impacts are the energy times the electricity mix of the server's location, sent to the BoaviztAPI as its country. A server located in the world (`XXX`) gets the module's `default-location` instead, with a warning; when that is the world too (the default), it is sent as Boavizta's world average (`WOR`), and the evaluation warns about it: that average can be far from the mix of the country the server actually runs in. Europe (`EEE`) is a location too, sent as Boavizta's European average.
