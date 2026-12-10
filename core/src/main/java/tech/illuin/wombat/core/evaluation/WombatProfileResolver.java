package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedServerProfile;
import tech.illuin.wombat.core.module.AssetProcessor;

import java.util.List;
import java.util.Optional;

/**
 * Resolves the profiles an asset is evaluated with, for assets whose declared profile is only a request to infer it: an
 * {@link tech.illuin.wombat.core.asset.profile.InferableProfile}.
 * <p>
 * Only consulted for the assets it {@link #accept(tech.illuin.wombat.core.asset.Asset) accepts}: the others are evaluated with their declared profile.
 * <p>
 * A host may record what it infers over time, so that each part of a range is evaluated with the profile inferred then:
 * the resolver tells how its profiles are {@link #record(AssetProfile) recorded} and {@link #restore(RecordedProfile)
 * read back}, which the host keeps without reading. By default, inferred server profiles are recorded in a neutral form
 * ({@link RecordedServerProfile}); a module recording more, or another kind of profile, overrides both.
 */
public interface WombatProfileResolver extends AssetProcessor
{
    /**
     * The asset's configuration over {@code declared}'s range (e.g. the namespaces to infer its hardware from) is read
     * through {@link tech.illuin.wombat.core.module.WombatServices#versions()}.
     *
     * @param declared a period over which the asset declared a profile, within a single version, aligned on the buckets
     *                 it is evaluated over
     * @return the profiles the asset is evaluated with over {@code declared}'s range, ordered and not overlapping: a
     *         resolver keeping no history of what it inferred returns a single period, spanning {@code declared}'s range.
     *         A declared profile there is nothing to infer from is returned as is.
     */
    List<ProfilePeriod> resolve(AssetIdentity identity, ProfilePeriod declared) throws WombatEvaluationException;

    /**
     * @param inferred a profile this resolver inferred
     * @return how a host keeps {@code inferred}; empty when it cannot be kept, the profile being inferred again then.
     *         By default, an inferred server profile in the neutral form, under {@link RecordedServerProfile#FORMAT}.
     */
    default Optional<RecordedProfile> record(AssetProfile inferred)
    {
        return RecordedServerProfile.record(inferred);
    }

    /**
     * Reads back what {@link #record(AssetProfile)} recorded, possibly by an earlier release of the module: a resolver
     * changing its format keeps reading the former ones.
     *
     * @return the profile {@code recorded} holds; empty when its format is not one this resolver reads, or it cannot be
     *         read, the profile being inferred as it is now then
     */
    default Optional<AssetProfile> restore(RecordedProfile recorded)
    {
        return RecordedServerProfile.restore(recorded);
    }
}
