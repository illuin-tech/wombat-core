package tech.illuin.wombat.core.asset;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

/**
 * What an asset declared over a time range: its profile and its settings. An asset has a new version whenever
 * either changes, so that a range one version covers is resolved with a single profile and settings.
 * <p>
 * The range is the version's own span, from the moment it became active to the moment it was replaced: its resolution
 * carries no meaning, and it need not be aligned on the buckets of the range an asset is evaluated over.
 */
public record AssetVersion(
    TimeRange range,
    AssetProfile profile,
    Settings settings
) {
    public AssetVersion
    {
        Objects.requireNonNull(range, "range");
        settings = Objects.requireNonNullElse(settings, Settings.NONE);
    }

    public static AssetVersion of(TimeRange range, AssetProfile profile, Settings settings)
    {
        return new AssetVersion(range, profile, settings);
    }

    /** The asset as it is now, over {@code range}. */
    public static AssetVersion current(Asset asset, TimeRange range)
    {
        return new AssetVersion(range, asset.profile(), asset.settings());
    }

    public AssetVersion over(TimeRange range)
    {
        return new AssetVersion(range, this.profile, this.settings);
    }

    /** Whether both declare the same profile and settings, whatever their ranges. */
    public boolean sameAs(AssetVersion other)
    {
        return other != null && Objects.equals(this.profile, other.profile) && Objects.equals(this.settings, other.settings);
    }
}
