package tech.illuin.wombat.module;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.module.AssetVersions;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@link AssetVersions} a resolver is given outside of an evaluator, in a test: an asset handed to a resolver through
 * {@link #identity(Asset)} is known as it is now, over any range, as with no history.
 */
public final class TestVersions
{
    private static final Map<AssetIdentity, Asset> ASSETS = new ConcurrentHashMap<>();

    /** Tells of the assets handed through {@link #identity(Asset)}. */
    public static final AssetVersions ANY = new AssetVersions()
    {
        @Override
        public AssetType type(AssetIdentity identity)
        {
            return asset(identity).type();
        }

        @Override
        public AssetVersion at(AssetIdentity identity, TimeRange range)
        {
            return AssetVersion.current(asset(identity), range);
        }
    };

    private TestVersions() {}

    /**
     * @return the identity of {@code asset}, which {@link #ANY} then tells of as it is now
     */
    public static AssetIdentity identity(Asset asset)
    {
        ASSETS.put(asset.identity(), asset);
        return asset.identity();
    }

    private static Asset asset(AssetIdentity identity)
    {
        Asset asset = ASSETS.get(identity);
        if (asset == null)
            throw new IllegalStateException("Asset " + identity.id() + " was not handed through TestVersions.identity");
        return asset;
    }
}
