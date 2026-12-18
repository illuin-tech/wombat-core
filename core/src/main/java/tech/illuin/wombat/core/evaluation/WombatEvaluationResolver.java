package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.module.AssetProcessor;
import tech.illuin.wombat.core.module.Settings;

public interface WombatEvaluationResolver extends AssetProcessor
{
    /**
     * Tells whether this resolver can evaluate an asset with {@code profile}.
     * <p>
     * Asked for each profile an asset is evaluated with, as an asset's profile may change kind from one period to
     * the next (e.g. declared, then inferred): {@link #accept(tech.illuin.wombat.core.asset.Asset)} only tells whether
     * this resolver serves the asset at all. A profile it rejects fails the asset's evaluation over that period.
     */
    default boolean acceptProfile(Profile profile)
    {
        return true;
    }

    /**
     * Evaluates {@code activity}, one bucket of what the asset identified by {@code identity} did, with what the asset
     * had over it.
     *
     * @param profile  the profile, declared or inferred, the asset is evaluated with over the activity's range, which this
     *                 resolver {@link #acceptProfile accepts}
     * @param settings the settings the asset had over the activity's range
     */
    AssetEvaluation resolve(
        AssetIdentity identity,
        Profile profile,
        Settings settings,
        ActivityData activity
    ) throws WombatEvaluationException;
}
