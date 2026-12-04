package tech.illuin.wombat.module.models_dev;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ModuleSettings;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.models_dev.connector.ModelsDevClientConfig;
import tech.illuin.wombat.module.models_dev.referential.ModelsDevReferential;

import java.util.Optional;

import static tech.illuin.wombat.module.models_dev.ModelsDevSettings.DEFAULT;

/**
 * Lists the labs and models of the <a href="https://models.dev">models.dev</a> catalog as a vocabulary, and provides no
 * other component.
 */
public class ModelsDevModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "models-dev", ServiceFamily.LLM);
    /** The labs and canonical model ids of the models.dev catalog */
    public static final Vocabulary VOCABULARY = Vocabulary.of("modelsdev");

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Lists the labs and models of the [models.dev](https://models.dev) catalog, for users to pick from.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/models-dev)\
            """);
    }

    @Override
    public Optional<Class<? extends ModuleSettings>> settingsClass()
    {
        return Optional.of(ModelsDevSettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> {
            ModelsDevSettings settings = services.settings(TYPE, ModelsDevSettings.class).orElse(DEFAULT);
            return new ModelsDevReferential(ModelsDevClientConfig.create(settings.uri(), settings.proxyUrl()));
        });
    }
}
