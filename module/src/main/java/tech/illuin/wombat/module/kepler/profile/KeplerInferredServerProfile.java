package tech.illuin.wombat.module.kepler.profile;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;

import java.util.List;

/**
 * A server inferred for Kepler's nodes, with the CPUs and GPUs Kepler reads, its disks being unknown.
 *
 * @param gpu       the GPUs of a node, null when Kepler reports none
 * @param nodeCount the number of nodes of this kind
 */
public record KeplerInferredServerProfile(
    Country location,
    Lifetime lifespan,
    CPU cpu,
    RAM ram,
    GPU gpu,
    int nodeCount,
    ProfileOrigin origin,
    List<String> warnings
) implements BareServerProfile, InferredProfile
{
    public KeplerInferredServerProfile
    {
        warnings = warnings != null ? List.copyOf(warnings) : List.of();
    }

    @Override
    public Disk ssd()
    {
        return null;
    }

    @Override
    public Disk hdd()
    {
        return null;
    }
}
