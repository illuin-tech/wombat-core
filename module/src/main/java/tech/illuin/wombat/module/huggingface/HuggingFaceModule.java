package tech.illuin.wombat.module.huggingface;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ModuleSettings;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.huggingface.connector.HuggingFaceClientConfig;
import tech.illuin.wombat.module.huggingface.referential.HuggingFaceReferential;

import java.util.Optional;

import static tech.illuin.wombat.module.huggingface.HuggingFaceSettings.DEFAULT;

/**
 * Lists the language models some authors publish on the <a href="https://huggingface.co">Hugging Face Hub</a> as a
 * vocabulary, and provides no other component.
 */
public class HuggingFaceModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "huggingface", ServiceFamily.LLM);
    /** The repository ids of the Hugging Face Hub */
    public static final Vocabulary VOCABULARY = Vocabulary.of("hf");

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Lists the open-weight language models of the main labs on the [Hugging Face Hub](https://huggingface.co), for users to pick from.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/huggingface)\
            """);
    }

    @Override
    public Optional<Class<? extends ModuleSettings>> settingsClass()
    {
        return Optional.of(HuggingFaceSettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> {
            HuggingFaceSettings settings = services.settings(TYPE, HuggingFaceSettings.class).orElse(DEFAULT);
            return new HuggingFaceReferential(HuggingFaceClientConfig.create(settings.uri(), settings.proxyUrl()), settings.authors());
        });
    }
}
