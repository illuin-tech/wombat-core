package tech.illuin.wombat.module;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;

/**
 * Resolves the profile of an asset as it is now, with what it declares.
 */
public final class ProfileResolution
{
    private ProfileResolution() {}

    /**
     * @return the profile {@code resolver} resolves from {@code asset}'s current declared profile, with where it comes from
     */
    public static ResolvedProfile resolveNow(WombatProfileResolver resolver, Asset asset) throws WombatEvaluationException
    {
        return resolver.resolve(asset.identity(), (InferableProfile) asset.profile(), asset.settings());
    }
}
