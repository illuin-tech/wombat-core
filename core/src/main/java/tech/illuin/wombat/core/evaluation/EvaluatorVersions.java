package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.module.AssetVersions;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The {@link AssetVersions} of an {@link AssetEvaluator}: the assets it resolves, and the versions it resolves them with.
 * <p>
 * While the evaluator resolves an asset, the versions it cut the range into are {@link #bind bound}: a resolver asking
 * for the version over the range it was handed, or a part of it, is told the one the evaluator resolves it with. Any
 * other range is read from the history, which must then tell a single version over it.
 */
final class EvaluatorVersions implements AssetVersions
{
    private final VersionHistory history;
    /* The assets the evaluator resolved last, by identity: those of its context, and those it was handed */
    private final Map<AssetIdentity, Asset> assets;
    /* The versions being resolved, by identity: two evaluations of an asset at once bind versions read from the same history */
    private final Map<AssetIdentity, List<AssetVersion>> bound;

    EvaluatorVersions(VersionHistory history)
    {
        this.history = history;
        this.assets = new ConcurrentHashMap<>();
        this.bound = new ConcurrentHashMap<>();
    }

    /**
     * Tells of {@code asset} as given: the asset of the context, or one the evaluator was handed (e.g. a simulated copy).
     */
    void track(Asset asset)
    {
        this.assets.put(asset.identity(), asset);
    }

    /**
     * Forgets the assets that left the context.
     */
    void retain(Set<AssetIdentity> identities)
    {
        this.assets.keySet().retainAll(identities);
    }

    /**
     * Tracks {@code asset} and binds {@code versions} until the returned binding is closed.
     */
    Binding bind(Asset asset, List<AssetVersion> versions)
    {
        this.track(asset);
        List<AssetVersion> list = this.bound.computeIfAbsent(asset.identity(), identity -> new CopyOnWriteArrayList<>());
        list.addAll(versions);
        return () -> versions.forEach(list::remove);
    }

    @Override
    public AssetType type(AssetIdentity identity)
    {
        return this.asset(identity).type();
    }

    @Override
    public AssetVersion at(AssetIdentity identity, TimeRange range)
    {
        for (AssetVersion version : this.bound.getOrDefault(identity, List.of()))
        {
            if (!version.range().start().isAfter(range.start()) && !version.range().end().isBefore(range.end()))
                return version;
        }
        return this.read(this.asset(identity), range);
    }

    /**
     * @return the version of the history active at the middle of every bucket of {@code range}, the asset as it is now
     *         when the history tells none
     * @throws IllegalStateException when the buckets of {@code range} fall into different versions
     */
    private AssetVersion read(Asset asset, TimeRange range)
    {
        List<AssetVersion> versions = this.history.versions(asset, range);
        if (versions == null || versions.isEmpty())
            return AssetVersion.current(asset, range);

        List<AssetVersion> sorted = sorted(versions);
        AssetVersion found = null;
        for (TimeRange bucket : range.split())
        {
            AssetVersion active = versionAt(sorted, bucket);
            if (found != null && !found.sameAs(active))
            {
                throw new IllegalStateException(
                    "Asset " + asset.identity().id() + " had several versions over " + range.start() + "/" + range.end() + ": its resolvers are handed ranges of a single one"
                );
            }
            found = active;
        }
        return found == null ? versionAt(sorted, range).over(range) : found.over(range);
    }

    private Asset asset(AssetIdentity identity)
    {
        Asset asset = this.assets.get(identity);
        if (asset == null)
            throw new IllegalStateException("Asset " + identity.id() + " is not resolved by this evaluator");
        return asset;
    }

    static List<AssetVersion> sorted(List<AssetVersion> versions)
    {
        return versions.stream()
            .sorted(Comparator.comparing((AssetVersion version) -> version.range().start()))
            .toList();
    }

    /**
     * @return the version active at the middle of {@code bucket}: the last one starting at or before it, the first one
     *         when none does
     */
    static AssetVersion versionAt(List<AssetVersion> sorted, TimeRange bucket)
    {
        AssetVersion active = sorted.getFirst();
        Instant middle = bucket.start().plus(Duration.between(bucket.start(), bucket.end()).dividedBy(2));
        for (AssetVersion version : sorted)
        {
            if (version.range().start().isAfter(middle))
                break;
            active = version;
        }
        return active;
    }

    @FunctionalInterface
    interface Binding extends AutoCloseable
    {
        @Override
        void close();
    }
}
