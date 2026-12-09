package tech.illuin.wombat.core.module;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.type.AssetType;

/**
 * What the resolvers know of the assets they resolve, which they are handed by identity: their type, and the version
 * they had over a range, its configuration in particular.
 * <p>
 * Read through {@link WombatServices#versions()}, from a resolver called by an
 * {@link tech.illuin.wombat.core.evaluation.AssetEvaluator}: the evaluator resolves a range with a single version, so
 * asking for the version over the range a resolver was handed, or any part of it, always tells one. The host never
 * provides it: it gives {@link #UNBOUND}, which each evaluator replaces with its own.
 */
public interface AssetVersions
{
    /** Outside of an evaluator: tells nothing, as there is no asset being resolved. */
    AssetVersions UNBOUND = new AssetVersions()
    {
        @Override
        public AssetType type(AssetIdentity identity)
        {
            throw new IllegalStateException("The type of asset " + identity.id() + " is only known to the resolvers an evaluator calls");
        }

        @Override
        public AssetVersion at(AssetIdentity identity, TimeRange range)
        {
            throw new IllegalStateException("The versions of asset " + identity.id() + " are only known to the resolvers an evaluator calls");
        }
    };

    /**
     * @return the type of the asset identified by {@code identity}, e.g. to tell its activity regime
     * @throws IllegalStateException when the asset is not being resolved
     */
    AssetType type(AssetIdentity identity);

    /**
     * @return the version the asset identified by {@code identity} had over {@code range}
     * @throws IllegalStateException when the asset is not being resolved, or had several versions over {@code range}:
     *                               a resolver asks for the range it was handed, or a part of it
     */
    AssetVersion at(AssetIdentity identity, TimeRange range);

    /**
     * @return the configuration the asset identified by {@code identity} had over {@code range}, as {@code expected}
     * @throws IllegalStateException as {@link #at(AssetIdentity, TimeRange)}, or when it is not an {@code expected}
     */
    default <C extends AssetConfiguration> C configuration(AssetIdentity identity, TimeRange range, Class<C> expected)
    {
        AssetConfiguration configuration = this.at(identity, range).configuration();
        if (!expected.isInstance(configuration))
        {
            throw new IllegalStateException(
                "Asset " + identity.id() + " has configuration " + configuration.getClass().getSimpleName() + ", not " + expected.getSimpleName()
            );
        }
        return expected.cast(configuration);
    }
}
