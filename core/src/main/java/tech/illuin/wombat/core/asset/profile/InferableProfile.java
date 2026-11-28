package tech.illuin.wombat.core.asset.profile;

/**
 * A declared profile which only asks for the profile to be inferred, by the
 * {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} of the asset's module.
 * <p>
 * It is what an asset declares, before any evaluation; the profile resolved from it is an {@link InferredProfile}.
 */
public interface InferableProfile extends AssetProfile
{
}
