package tech.illuin.wombat.core.asset.profile;

/**
 * A declared profile which only asks for the profile to be inferred, by the
 * {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} of the asset's module.
 * <p>
 * It is what an asset declares, before any evaluation, and only an asset the monitor polls can declare it; the profile
 * resolved from it is a {@link ResolvedProfile}, which the monitor submits to the history.
 */
public interface InferableProfile extends Profile
{
}
