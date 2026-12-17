package tech.illuin.wombat.module.llm_anthropic;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.llm_anthropic.activity.LLMAnthropicActivityResolver;
import tech.illuin.wombat.module.llm_anthropic.connector.AnthropicClientConfig;

import java.util.Optional;

public class LLMAnthropicModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "llm-anthropic", ActivityRegime.MEASURED, ServiceFamily.LLM);
    /** The model ids of its API, as reported in its usage */
    public static final Vocabulary VOCABULARY = Vocabulary.of("anthropic");
    /** The provider of every model the module reports, the one term its referential lists */
    public static final ModelProviderId PROVIDER = ModelProviderId.of(VOCABULARY, "anthropic");

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Reads the output tokens consumed per Claude model from the [Anthropic Admin API usage report](https://docs.anthropic.com/en/api/usage-cost-api), on demand.

            It fits an organization using Claude through the Anthropic API: Anthropic stays the system of record, and nothing is polled nor stored in Wombat.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/llm-anthropic)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(LLMAnthropicProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(LLMAnthropicSettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> Referential.of(VOCABULARY, () -> PROVIDER));
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> new LLMAnthropicActivityResolver(
            AnthropicClientConfig.create((LLMAnthropicSettings) asset.settings(), services.secrets())
        ));
    }
}
