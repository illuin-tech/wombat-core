package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.AssetProcessor;
import tech.illuin.wombat.core.module.Settings;

/**
 * Resolves the profile an asset is evaluated with, for assets whose declared profile is only a request to infer it: an
 * {@link tech.illuin.wombat.core.asset.profile.InferableProfile}.
 * <p>
 * It tells what the asset looks like now, e.g. the nodes its cluster runs on: what it looked like before is a host's
 * history, which records what this resolver tells over time (see
 * {@link tech.illuin.wombat.core.context.VersionHistory#inferred}).
 */
public interface WombatProfileResolver extends AssetProcessor
{
    /**
     * @param declared the profile the asset declared, possibly the hints of what to infer
     * @param settings the settings the asset declared along, e.g. the namespaces to infer the hardware from
     * @return the profile inferred now; {@code declared} as is when there is nothing to infer from it
     */
    AssetProfile resolve(AssetIdentity identity, AssetProfile declared, Settings settings) throws WombatEvaluationException;
}
