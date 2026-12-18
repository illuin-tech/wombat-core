package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.module.AssetProcessor;
import tech.illuin.wombat.core.module.Settings;

/**
 * Resolves the profile an asset is evaluated with, for assets whose declared profile is only a request to infer it: an
 * {@link tech.illuin.wombat.core.asset.profile.InferableProfile}.
 * <p>
 * The {@link tech.illuin.wombat.core.source.AssetMonitor} calls it on each heartbeat of such an asset, which only a
 * module whose settings are {@link tech.illuin.wombat.core.source.Monitorable} can have, and submits what it tells to
 * the {@link tech.illuin.wombat.core.context.VersionHistory}. It tells what the asset looks like now, e.g. the nodes its
 * cluster runs on, fetched on each call: the monitor's period paces it, and the history keeps what changed.
 * <p>
 * The resolved profile is one of its module's own, which its module's
 * {@link tech.illuin.wombat.core.module.WombatModule#profileClass() profile class} reads: a host reads it back from its
 * history with that class, and a simulation copies it as a declared profile.
 */
public interface WombatProfileResolver extends AssetProcessor
{
    /**
     * @param declared the profile the asset declared, the hints of what to infer
     * @param settings the settings the asset has, e.g. the namespaces to infer the hardware from
     * @return the profile inferred now, with where it comes from and what it had to assume
     */
    ResolvedProfile resolve(AssetIdentity identity, Profile declared, Settings settings) throws WombatEvaluationException;
}
