package tech.illuin.wombat.module.kepler.profile;

import tech.illuin.wombat.core.asset.profile.ProfileOrigin;

/**
 * Where a profile inferred for Kepler's nodes comes from when kube-state-metrics does not tell their capacity. Profiles
 * sized after that capacity come from {@code KubernetesProfileOrigin.NODES}.
 */
public enum KeplerProfileOrigin implements ProfileOrigin
{
    /** The nodes' CPUs as Kepler reads them, their memory assumed. */
    KEPLER_CPU_INFO,
}
