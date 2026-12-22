package tech.illuin.wombat.core.asset.profile.recorded;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;

import java.util.List;

/**
 * An inferred bare server profile, read back from its {@link RecordedServerProfile neutral form}.
 */
//FIXME: this should probably be dropped in favour of module-specific implementations of BareServerProfile x InferredProfile
public record RecordedBareServerProfile(
    Country location,
    Lifetime lifespan,
    CPU cpu,
    RAM ram,
    Disk ssd,
    Disk hdd,
    GPU gpu,
    int nodeCount,
    RecordedOrigin origin,
    List<String> warnings
) implements BareServerProfile, RecordedServerProfile
{
    public RecordedBareServerProfile
    {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
