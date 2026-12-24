# Scaleway Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.scaleway`                           |
| **Kind**           | Family module                                                  |
| **Family**         | `KUBERNETES_CONTAINER`                                         |
| **Java Class**     | `tech.illuin.wombat.module.scaleway.ScalewayModule`            |
| **Components**     | `referential`                                                  |
| **Vocabulary**     | `scaleway`: Scaleway itself, and the instance types of its product catalog |

## Description

The **Scaleway Module** lists the instance types of [Scaleway](https://www.scaleway.com), for users to pick from when they describe a cloud server. It provides no other component: it neither sources nor evaluates any asset.

It reads the public product catalog of Scaleway's API, which needs no account nor API key.

You can use a `scaleway` term like any other [term](../type-glossary.md#term), but the other modules don't speak this vocabulary: it is up to the host's term resolver to find their equivalent, e.g. that `scaleway:PRO2-L` is `boavizta:pro2-l`.

## Vocabulary

The referential lists the provider, `scaleway:scaleway`, then each instance type under the name Scaleway gives it, in upper case, e.g. `scaleway:PRO2-L`.

The instance types Scaleway has retired (e.g. `ENT1-L`) are listed too, as the catalog still names them. It does not say what they are made of, so they only have a provider.

An instance type's metadata:

| Key | Type | Value |
|---|---|---|
| `provider-id` | `term` | its cloud provider, always `scaleway:scaleway` |
| `vcpus` | `numeric` | its number of virtual CPUs, a count |
| `memory` | `numeric` | its memory, in GiB |
| `gpus` | `numeric` | its number of GPUs, a count; left out when the catalog gives none |

## Settings

The module calls the public API unless given settings (`ScalewaySettings`), e.g. to reach it through a proxy.

```yaml
uri: "https://api.scaleway.com/" # required - Base URI of the Scaleway API.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```
