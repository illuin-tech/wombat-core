package tech.illuin.wombat.module;

import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.kepler.KeplerModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_metrics.KubernetesMetricsModule;
import tech.illuin.wombat.module.kubernetes_static.KubernetesStaticModule;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicModule;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterCostModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule;
import tech.illuin.wombat.module.llm_metrics.LLMMetricsModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.module.models_dev.ModelsDevModule;
import tech.illuin.wombat.module.openmodels.OpenModelsModule;
import tech.illuin.wombat.module.ovhcloud.OVHCloudModule;
import tech.illuin.wombat.module.scaleway.ScalewayModule;
import tech.illuin.wombat.module.scaphandre.ScaphandreModule;

import java.util.List;

/**
 * The modules shipped in {@code wombat-core-module}, to hand them to a {@code WombatCore} without listing them one by
 * one.
 */
public final class CoreModules
{
    private CoreModules() {}

    /**
     * @return new instances, so that no two cores share one, in the order of the {@code META-INF/services} file: family
     *         modules last, in the order they are tried in
     */
    public static List<WombatModule> all()
    {
        return List.of(
            new KubernetesAPIModule(),
            new KubernetesStaticModule(),
            new KeplerModule(),
            new ScaphandreModule(),
            new LLMAnthropicModule(),
            new LLMOpenRouterModule(),
            new LLMOpenAIModule(),
            new LLMVertexAIModule(),
            new LLMPrometheusModule(),
            new LLMStaticModule(),
            new KubernetesMetricsModule(),
            new LLMOpenRouterCostModule(),
            new LLMMetricsModule(),
            new BoaviztaModule(),
            new EcologitsModule(),
            new ModelsDevModule(),
            new HuggingFaceModule(),
            new OpenModelsModule(),
            new OVHCloudModule(),
            new ScalewayModule()
        );
    }
}
