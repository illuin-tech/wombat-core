package tech.illuin.wombat.core.module;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.source.WombatSource;

import java.util.Optional;

/**
 * Declares how the assets a module serves are sourced and evaluated.
 * <p>
 * A module serves the assets of the {@code AssetType} it defines, or every asset of a family when its type is a
 * {@code FamilyType}, e.g. an impact methodology (see {@link ModuleType}). Each feature is provided as a
 * {@link ProcessorFactory}, invoked once per asset; an empty factory means the module does not provide that feature.
 * <p>
 * For a given asset and feature, the module of the asset's type is asked first, then the family modules of its family
 * in the order they were registered: the first component to {@link AssetProcessor#accept(Asset) accept} the asset serves
 * it.
 */
public interface WombatModule
{
    ModuleType type();

    /**
     * @return what the module is for, in Markdown, linking to its documentation; empty when it has none
     *         <p>
     *         It states the module's intent, not its full documentation: that belongs in the pages it links to.
     */
    default Optional<String> description()
    {
        return Optional.empty();
    }

    /**
     * @return the class the profiles of the module's {@code AssetType} are read as; empty for a {@code FamilyType}, which
     *         defines no asset
     */
    default Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.empty();
    }

    /**
     * @return the class of the module's {@link Settings}, its own and those of each of its assets; empty when it has none
     */
    default Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.empty();
    }

    /**
     * @return the factory of the vocabulary the module speaks, with the terms of it the module knows; empty when it has
     *         none of its own, e.g. when it passes on the terms users write
     */
    default Optional<ReferentialFactory> referential()
    {
        return Optional.empty();
    }

    default void close() {}

    default Optional<ProcessorFactory<WombatSource>> source()
    {
        return Optional.empty();
    }

    default Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.empty();
    }

    default Optional<ProcessorFactory<WombatEvaluationResolver>> impactResolver()
    {
        return Optional.empty();
    }

    default Optional<ProcessorFactory<WombatEvaluationResolver>> costResolver()
    {
        return Optional.empty();
    }

    default Optional<ProcessorFactory<WombatProfileResolver>> profileResolver()
    {
        return Optional.empty();
    }
}
