package tech.illuin.wombat.module.llm_openai;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.llm_openai.activity.LLMOpenAIActivityResolver;
import tech.illuin.wombat.module.llm_openai.connector.OpenAIClientConfig;

import java.util.Optional;

public class LLMOpenAIModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "llm-openai", ActivityRegime.MEASURED, ServiceFamily.LLM);
    /** The model ids of its API, as reported in its usage */
    public static final Vocabulary VOCABULARY = Vocabulary.of("openai");
    /** The provider of every model the module reports, the one term its referential lists */
    public static final ModelProviderId PROVIDER = ModelProviderId.of(VOCABULARY, "openai");

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Reads the output tokens and request counts consumed per model from the [OpenAI organization usage API](https://platform.openai.com/docs/api-reference/usage), on demand.

            It fits an organization using models through the OpenAI API: OpenAI stays the system of record, and nothing is polled nor stored in Wombat.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/llm-openai)\
            """);
    }

    @Override
    public Optional<Class<? extends Profile>> profileClass()
    {
        return Optional.of(LLMOpenAIProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(LLMOpenAISettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> Referential.of(VOCABULARY, () -> PROVIDER));
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> new LLMOpenAIActivityResolver(
            OpenAIClientConfig.create((LLMOpenAISettings) asset.settings(), services.secrets())
        ));
    }
}
