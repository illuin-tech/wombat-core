package tech.illuin.wombat.core.asset;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.profile.AssetProfile;

import java.util.Objects;

/**
 * What an asset declared over a time range: its profile and its configuration. An asset has a new version whenever
 * either changes, so that a range one version covers is resolved with a single profile and configuration.
 * <p>
 * The range is the version's own span, from the moment it became active to the moment it was replaced: its resolution
 * carries no meaning, and it need not be aligned on the buckets of the range an asset is evaluated over.
 */
public record AssetVersion(
    TimeRange range,
    AssetProfile profile,
    AssetConfiguration configuration
) {
    public AssetVersion
    {
        Objects.requireNonNull(range, "range");
        configuration = Objects.requireNonNullElse(configuration, AssetConfiguration.NONE);
    }

    public static AssetVersion of(TimeRange range, AssetProfile profile, AssetConfiguration configuration)
    {
        return new AssetVersion(range, profile, configuration);
    }

    /** The asset as it is now, over {@code range}. */
    public static AssetVersion current(Asset asset, TimeRange range)
    {
        return new AssetVersion(range, asset.profile(), asset.configuration());
    }

    public AssetVersion over(TimeRange range)
    {
        return new AssetVersion(range, this.profile, this.configuration);
    }

    /** Whether both declare the same profile and configuration, whatever their ranges. */
    public boolean sameAs(AssetVersion other)
    {
        return other != null && Objects.equals(this.profile, other.profile) && Objects.equals(this.configuration, other.configuration);
    }
}
