package tech.illuin.wombat.core.asset.profile;

import tech.illuin.wombat.core.activity.commons.TimeRange;

import java.util.Objects;

/**
 * A profile and the time range over which an asset had it.
 * <p>
 * The range is the period's own span, from the moment the profile became active to the moment it was replaced: its
 * resolution carries no meaning, and it need not be aligned on the buckets of the range an asset is evaluated over.
 */
public record ProfilePeriod(
    TimeRange range,
    AssetProfile profile
) {
    public ProfilePeriod
    {
        Objects.requireNonNull(range, "range");
    }

    public static ProfilePeriod of(TimeRange range, AssetProfile profile)
    {
        return new ProfilePeriod(range, profile);
    }
}
