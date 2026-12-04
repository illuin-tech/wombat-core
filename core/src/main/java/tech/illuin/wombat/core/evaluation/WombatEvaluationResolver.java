package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.AssetProcessor;

public interface WombatEvaluationResolver extends AssetProcessor
{
    /**
     * Tells whether this resolver can evaluate an asset with {@code profile}.
     * <p>
     * Asked for each profile an asset is evaluated with, as an asset's profile may change kind from one period to
     * the next (e.g. declared, then inferred): {@link #accept(tech.illuin.wombat.core.asset.Asset)} only tells whether
     * this resolver serves the asset at all. A profile it rejects fails the asset's evaluation over that period.
     */
    default boolean acceptProfile(AssetProfile profile)
    {
        return true;
    }

    /**
     * Evaluates {@code activity}, which {@code asset} had while its profile was {@code profile}.
     * <p>
     * The profile is read from {@code profile}, never from {@link Asset#profile()}: that one is the asset's current
     * declared profile, while {@code profile} is the one, declared or inferred, it had over the activity's range.
     *
     * @param profile the profile the asset is evaluated with, which this resolver {@link #acceptProfile accepts}
     */
    AssetEvaluation resolve(Asset asset, AssetProfile profile, ActivityData activity) throws WombatEvaluationException;
}
