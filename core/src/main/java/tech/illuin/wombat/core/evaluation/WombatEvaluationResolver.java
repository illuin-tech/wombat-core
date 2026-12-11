package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.asset.AssetIdentity;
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
     * Evaluates {@code activity}, which the asset identified by {@code identity} had while its profile was {@code profile}.
     * <p>
     * The profile is the one, declared or inferred, the asset had over the activity's range; its type and its
     * configuration then are read through {@link tech.illuin.wombat.core.module.WombatServices#versions()}.
     *
     * @param profile the profile the asset is evaluated with, which this resolver {@link #acceptProfile accepts}
     */
    AssetEvaluation resolve(AssetIdentity identity, AssetProfile profile, ActivityData activity) throws WombatEvaluationException;
}
