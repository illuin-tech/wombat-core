package tech.illuin.wombat.module;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;

import java.time.Instant;
import java.util.List;

/**
 * Resolves the profile of an asset as profile-resolvers keeping no history do, over a single period.
 */
public final class ProfileResolution
{
    private static final TimeRange ANY = TimeRange.between(Instant.EPOCH, Instant.EPOCH.plusSeconds(3_600));

    private ProfileResolution() {}

    /**
     * @return the profile {@code resolver} evaluates {@code asset}'s current declared profile with
     */
    public static AssetProfile resolveNow(WombatProfileResolver resolver, Asset asset) throws WombatEvaluationException
    {
        List<ProfilePeriod> periods = resolver.resolve(TestVersions.identity(asset), ProfilePeriod.of(ANY, asset.profile()));
        if (periods.size() != 1 || !periods.getFirst().range().equals(ANY))
            throw new AssertionError("A resolver keeping no history must resolve a single period spanning the declared one, got " + periods);
        return periods.getFirst().profile();
    }
}
