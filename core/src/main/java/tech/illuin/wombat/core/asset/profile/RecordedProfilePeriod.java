package tech.illuin.wombat.core.asset.profile;

import tech.illuin.wombat.core.activity.commons.TimeRange;

import java.util.Objects;

/**
 * A profile recorded as inferred, and the time range over which it was the one inferred.
 */
public record RecordedProfilePeriod(TimeRange range, RecordedProfile profile)
{
    public RecordedProfilePeriod
    {
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(profile, "profile");
    }

    public static RecordedProfilePeriod of(TimeRange range, RecordedProfile profile)
    {
        return new RecordedProfilePeriod(range, profile);
    }
}
