# OVHcloud Module

| Property           | Value                                                          |
|--------------------|----------------------------------------------------------------|
| **Technical Name** | `tech.illuin.wombat-module.ovhcloud`                           |
| **Kind**           | Family module                                                  |
| **Family**         | `KUBERNETES_CONTAINER`                                         |
| **Java Class**     | `tech.illuin.wombat.module.ovhcloud.OVHCloudModule`            |
| **Components**     | `referential`                                                  |
| **Vocabulary**     | `ovhcloud`: OVHcloud itself, and the instance types of its Public Cloud catalog |

## Description

The **OVHcloud Module** lists the instance types of the [OVHcloud](https://www.ovhcloud.com) Public Cloud, for users to pick from when they describe a cloud server. It provides no other component: it neither sources nor evaluates any asset.

It reads the catalog OVHcloud's API publishes, which needs no account nor API key.

You can use an `ovhcloud` term like any other [term](../type-glossary.md#term), but the other modules don't speak this vocabulary: it is up to the host's term resolver to find their equivalent, e.g. that `ovhcloud:b3-16` is `boavizta:b3-16`.

## Vocabulary

The referential lists the provider, `ovhcloud:ovhcloud`, then each instance type under the name OVHcloud gives it, e.g. `ovhcloud:b3-16`.

Windows instance types (e.g. `win-b2-60`) are left out, as they are the Linux ones with a license. So are the few instances the catalog sells without saying what they are made of.

An instance type's metadata:

| Key | Type | Value |
|---|---|---|
| `provider-id` | `term` | its cloud provider, always `ovhcloud:ovhcloud` |
| `vcpus` | `numeric` | its number of virtual CPUs, a count |
| `memory` | `numeric` | its memory, in GB |
| `gpus` | `numeric` | its number of GPUs, a count; left out when the catalog gives none |

## Settings

The module calls the public API unless given settings (`OVHCloudSettings`), e.g. to reach it through a proxy.

```yaml
uri: "https://api.ovh.com/1.0/" # required - Base URI of the OVHcloud API, version included.
proxy-url: "http://proxy.example.com:3128" # optional - HTTP proxy URL, with a host and a port.
```
