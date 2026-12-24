package tech.illuin.wombat.module;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.kepler.KeplerModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_metrics.KubernetesMetricsModule;
import tech.illuin.wombat.module.kubernetes_static.KubernetesStaticModule;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterCostModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule;
import tech.illuin.wombat.module.llm_metrics.LLMMetricsModule;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.module.models_dev.ModelsDevModule;
import tech.illuin.wombat.module.openmodels.OpenModelsModule;
import tech.illuin.wombat.module.ovhcloud.OVHCloudModule;
import tech.illuin.wombat.module.scaleway.ScalewayModule;
import tech.illuin.wombat.module.scaphandre.ScaphandreModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

public class WombatModuleSPITest
{
    private static final WombatServices SERVICES = new WombatServices(
        SecretResolver.standard(),
        new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
        TermResolver.DIRECT,
        Map.of(),
        null
    );

    @Test
    void serviceLoader_discoversAllBuiltInModules()
    {
        ServiceLoader<WombatModule> loader = ServiceLoader.load(WombatModule.class);
        List<WombatModule> modules = new ArrayList<>();
        loader.forEach(modules::add);

        assertEquals(20, modules.size());
        Set<Class<? extends WombatModule>> moduleClasses = modules.stream()
            .map(WombatModule::getClass)
            .collect(Collectors.toSet());

        assertTrue(moduleClasses.contains(KubernetesAPIModule.class));
        assertTrue(moduleClasses.contains(KubernetesStaticModule.class));
        assertTrue(moduleClasses.contains(LLMAnthropicModule.class));
        assertTrue(moduleClasses.contains(LLMOpenRouterModule.class));
        assertTrue(moduleClasses.contains(LLMOpenRouterCostModule.class));
        assertTrue(moduleClasses.contains(LLMOpenAIModule.class));
        assertTrue(moduleClasses.contains(LLMVertexAIModule.class));
        assertTrue(moduleClasses.contains(LLMPrometheusModule.class));
        assertTrue(moduleClasses.contains(LLMStaticModule.class));
        assertTrue(moduleClasses.contains(KubernetesMetricsModule.class));
        assertTrue(moduleClasses.contains(LLMMetricsModule.class));
        assertTrue(moduleClasses.contains(BoaviztaModule.class));
        assertTrue(moduleClasses.contains(EcologitsModule.class));
        assertTrue(moduleClasses.contains(ModelsDevModule.class));
        assertTrue(moduleClasses.contains(HuggingFaceModule.class));
        assertTrue(moduleClasses.contains(OpenModelsModule.class));
        assertTrue(moduleClasses.contains(OVHCloudModule.class));
        assertTrue(moduleClasses.contains(ScalewayModule.class));
    }

    @Test
    void coreModules_listTheServiceLoaderModulesInTheSameOrder()
    {
        List<Class<? extends WombatModule>> discovered = ServiceLoader.load(WombatModule.class).stream()
            .<Class<? extends WombatModule>>map(ServiceLoader.Provider::type)
            .toList();
        List<Class<? extends WombatModule>> listed = CoreModules.all().stream()
            .<Class<? extends WombatModule>>map(WombatModule::getClass)
            .toList();

        assertEquals(discovered, listed);
    }

    @Test
    void moduleTypes_useCorrectNamespaceAndNames()
    {
        assertEquals("tech.illuin.wombat-module.kubernetes-api", KubernetesAPIModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-anthropic", LLMAnthropicModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-openrouter", LLMOpenRouterModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-openrouter-cost", LLMOpenRouterCostModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-openai", LLMOpenAIModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.kubernetes-static", KubernetesStaticModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.kepler", KeplerModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.scaphandre", ScaphandreModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-vertexai", LLMVertexAIModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-prometheus", LLMPrometheusModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-static", LLMStaticModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.kubernetes-metrics", KubernetesMetricsModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.llm-metrics", LLMMetricsModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.boavizta", BoaviztaModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.ecologits", EcologitsModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.models-dev", ModelsDevModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.huggingface", HuggingFaceModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.openmodels", OpenModelsModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.ovhcloud", OVHCloudModule.TYPE.name());
        assertEquals("tech.illuin.wombat-module.scaleway", ScalewayModule.TYPE.name());
    }

    @Test
    void modules_describeThemselvesAndLinkToTheirDocumentation()
    {
        for (WombatModule module : CoreModules.all())
        {
            String localName = module.type().localName();
            String description = module.description().orElse("");
            assertTrue(!description.isBlank(), localName + " has no description");
            assertTrue(description.contains("(" + DOCS + localName + ")"), localName + " does not link to its documentation");
            assertTrue(Files.exists(Path.of("..", "doc", "module", localName + ".md")), localName + " has no documentation page");
            /* A paragraph is one line, so that any client can lay it out */
            assertFalse(PARAGRAPH_BREAK.matcher(description).replaceAll("").contains("\n"), localName + " breaks a line within a paragraph");
            assertFalse(description.endsWith("\n"), localName + " ends with a line break");
        }
    }

    @Test
    void coreModules_declareDistinctVocabularies()
    {
        List<Vocabulary> vocabularies = CoreModules.all().stream()
            .map(WombatModule::referential)
            .flatMap(Optional::stream)
            .map(factory -> factory.create(SERVICES))
            .map(Referential::vocabulary)
            .toList();

        assertEquals(List.of(Vocabulary.of("anthropic"), Vocabulary.of("openrouter"), Vocabulary.of("openai"), Vocabulary.of("vertexai"), Vocabulary.of("boavizta"), Vocabulary.of("ecologits"), Vocabulary.of("modelsdev"), Vocabulary.of("hf"), Vocabulary.of("openmodels"), Vocabulary.of("ovhcloud"), Vocabulary.of("scaleway")), vocabularies);
    }

    private static final String DOCS = "https://illuin-tech.github.io/wombat-core/#/doc/module/";
    private static final Pattern PARAGRAPH_BREAK = Pattern.compile("\n\n");
}
