package tech.illuin.wombat.module.llm_vertexai;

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
import tech.illuin.wombat.module.llm_vertexai.activity.LLMVertexAIActivityResolver;
import tech.illuin.wombat.module.llm_vertexai.connector.GoogleClientConfig;

import java.util.Optional;

public class LLMVertexAIModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "llm-vertexai", ActivityRegime.MEASURED, ServiceFamily.LLM);
    /** The model ids of its API, as reported in its usage */
    public static final Vocabulary VOCABULARY = Vocabulary.of("vertexai");
    /** The provider of every model the module reports, the one term its referential lists */
    public static final ModelProviderId PROVIDER = ModelProviderId.of(VOCABULARY, "google");

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Reads the output tokens of the models served through Vertex AI, such as Gemini, from the [Google Cloud Monitoring API](https://cloud.google.com/monitoring/api/v3), on demand.

            It fits LLM workloads on Google Cloud, scoped to a project, a folder or an organization: nothing is polled nor stored in Wombat.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/llm-vertexai)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(LLMVertexAIProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(LLMVertexAISettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> Referential.of(VOCABULARY, () -> PROVIDER));
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> new LLMVertexAIActivityResolver(
            GoogleClientConfig.create((LLMVertexAISettings) asset.settings(), services.secrets()),
            services.versions()
        ));
    }
}
