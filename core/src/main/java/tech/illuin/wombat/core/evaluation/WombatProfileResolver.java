package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.module.AssetProcessor;

import java.util.List;

/**
 * Resolves the profiles an asset is evaluated with, for assets whose declared profile is only a request to infer it: an
 * {@link tech.illuin.wombat.core.asset.profile.InferableProfile}.
 * <p>
 * Only consulted for the assets it {@link #accept(tech.illuin.wombat.core.asset.Asset) accepts}: the others are evaluated with their declared profile.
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
}
