package tech.illuin.wombat.core.context;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.SparseVersioned;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The history of a host that keeps none: each asset as it declares its profile now, and the last profile resolved for
 * it over all time, for as long as it declares the profile that one was resolved from.
 */
public final class InMemoryVersionHistory implements VersionHistory
{
    private final Map<AssetIdentity, Submission> submissions = new ConcurrentHashMap<>();

    @Override
    public SparseVersioned<ResolvedProfile> inferred(Asset asset, TimeRange range)
    {
        return Optional.ofNullable(this.submissions.get(asset.identity()))
            .filter(submission -> submission.declared().equals(asset.profile()))
            .map(submission -> SparseVersioned.of(submission.resolved()))
            .orElseGet(SparseVersioned::empty);
    }

    @Override
    public void submit(Asset asset, ResolvedProfile resolved, Instant at)
    {
        this.submissions.put(asset.identity(), new Submission(asset.profile(), resolved));
    }

    /* The declared profile is kept along, so that what was resolved from it is no longer told once it changes */
    private record Submission(Profile declared, ResolvedProfile resolved) {}
}
