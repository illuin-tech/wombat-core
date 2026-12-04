package tech.illuin.wombat.module.openmodels;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ModuleSettings;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.openmodels.connector.OpenModelsClient;
import tech.illuin.wombat.module.openmodels.connector.OpenModelsClientConfig;
import tech.illuin.wombat.module.openmodels.referential.OpenModelsReferential;

import java.util.Optional;

import static tech.illuin.wombat.module.openmodels.OpenModelsSettings.DEFAULT;

/**
 * The models and inference providers of the OpenModels registry, as a referential only: it serves no asset.
 */
public class OpenModelsModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "openmodels", ServiceFamily.LLM);
    /** The model and provider ids of the OpenModels registry */
    public static final Vocabulary VOCABULARY = Vocabulary.of("openmodels");

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Lists the models and inference providers of the [OpenModels](https://openmodels.run) registry, with each provider's prices for the models it serves.

            It serves no asset: its terms are suggestions, and its entries what the host knows of them.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/openmodels)\
            """);
    }

    @Override
    public Optional<Class<? extends ModuleSettings>> settingsClass()
    {
        return Optional.of(OpenModelsSettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> new OpenModelsReferential(client(services)));
    }

    private static OpenModelsClient client(WombatServices services)
    {
        OpenModelsSettings settings = services.settings(TYPE, OpenModelsSettings.class).orElse(DEFAULT);
        return OpenModelsClientConfig.create(settings.uri(), settings.proxyUrl());
    }
}
