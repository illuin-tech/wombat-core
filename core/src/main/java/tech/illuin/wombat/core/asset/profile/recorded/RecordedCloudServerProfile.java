package tech.illuin.wombat.core.asset.profile.recorded;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.kubernetes.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

import java.util.List;

/**
 * An inferred cloud server profile, read back from its {@link RecordedServerProfile neutral form}.
 */
//FIXME: this should probably be dropped in favour of module-specific implementations of CloudServerProfile x InferredProfile
public record RecordedCloudServerProfile(
    ServerProviderId provider,
    CloudInstanceId instanceType,
    Country location,
    Lifetime lifespan,
    int nodeCount,
    RecordedOrigin origin,
    List<String> warnings
) implements CloudServerProfile, RecordedServerProfile
{
    public RecordedCloudServerProfile
    {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
