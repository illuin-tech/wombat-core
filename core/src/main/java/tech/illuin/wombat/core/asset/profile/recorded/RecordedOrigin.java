package tech.illuin.wombat.core.asset.profile.recorded;

import tech.illuin.wombat.core.asset.profile.ProfileOrigin;

/**
 * The origin of a recorded profile, as told when it was inferred: read back as is, whatever module told it.
 */
public record RecordedOrigin(String name, String label, String description) implements ProfileOrigin
{
    public static RecordedOrigin of(ProfileOrigin origin)
    {
        return origin instanceof RecordedOrigin recorded ? recorded : new RecordedOrigin(origin.name(), origin.label(), origin.description());
    }
}
