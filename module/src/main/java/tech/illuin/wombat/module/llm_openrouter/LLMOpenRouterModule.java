package tech.illuin.wombat.module.llm_openrouter;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.llm_openrouter.activity.LLMOpenRouterActivityResolver;
import tech.illuin.wombat.module.llm_openrouter.connector.OpenRouterClientConfig;
import tech.illuin.wombat.module.llm_openrouter.referential.OpenRouterReferential;

import java.util.Optional;

public class LLMOpenRouterModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "llm-openrouter", ActivityRegime.MEASURED, ServiceFamily.LLM);
    /** The models of OpenRouter's catalog by permaslug, and their authors */
    public static final Vocabulary VOCABULARY = Vocabulary.of("openrouter");

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Reads the tokens and requests per model from the [OpenRouter analytics](https://openrouter.ai/docs/api/api-reference/analytics/query-analytics-data), on demand.

            It fits an organization routing its LLM traffic through OpenRouter: OpenRouter stays the system of record, and nothing is polled nor stored in Wombat.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/llm-openrouter)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(LLMOpenRouterProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(LLMOpenRouterSettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> new OpenRouterReferential(OpenRouterClientConfig.create(settings(services), null)));
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> {
            LLMOpenRouterSettings settings = (LLMOpenRouterSettings) asset.settings();
            if (settings.managementKey() == null)
                throw new IllegalArgumentException("Asset " + asset.identity().id() + " sets no managementKey");
            return new LLMOpenRouterActivityResolver(OpenRouterClientConfig.create(
                settings.over(settings(services)),
                services.secrets().requireAsync(settings.managementKey().value())
            ), services.terms());
        });
    }

    /**
     * @return the settings given to this module
     */
    public static LLMOpenRouterSettings settings(WombatServices services)
    {
        return services.settings(TYPE, LLMOpenRouterSettings.class).orElse(LLMOpenRouterSettings.DEFAULT);
    }
}
