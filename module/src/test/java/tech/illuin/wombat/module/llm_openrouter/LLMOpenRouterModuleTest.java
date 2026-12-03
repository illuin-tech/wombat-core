package tech.illuin.wombat.module.llm_openrouter;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.ModuleSettings;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.llm_openrouter.activity.LLMOpenRouterActivityResolver;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class LLMOpenRouterModuleTest
{
    private final LLMOpenRouterModule module = new LLMOpenRouterModule();

    @Test
    void declaresTheOpenRouterLLMAssetTypeAndItsSettings()
    {
        assertEquals(LLMOpenRouterModule.TYPE, this.module.type());
        assertEquals(Optional.of(LLMOpenRouterAsset.class), this.module.assetClass());
        assertEquals(Optional.of(LLMOpenRouterSettings.class), this.module.settingsClass());
    }

    @Test
    void providesAnActivityResolverAReferentialAndNoSource()
    {
        // Building the clients does not dial OpenRouter.
        ProcessorFactory<WombatActivityResolver> factory = this.module.activityResolver().orElseThrow();
        assertInstanceOf(LLMOpenRouterActivityResolver.class, factory.create(services(Map.of(EnvironmentSecretResolver.PREFIX + "OPENROUTER_MANAGEMENT_KEY", "k"), List.of()), asset(null, null)));
        assertEquals(LLMOpenRouterModule.VOCABULARY, this.module.referential().orElseThrow().create(services(Map.of(), List.of())).vocabulary());
        assertTrue(this.module.source().isEmpty());
    }

    @Test
    void creatingTheResolverFailsWhenTheManagementKeyIsUnset()
    {
        ProcessorFactory<WombatActivityResolver> factory = this.module.activityResolver().orElseThrow();
        MissingSecretException e = assertThrows(MissingSecretException.class, () -> factory.create(services(Map.of(), List.of()), asset(null, null)));

        assertEquals("OPENROUTER_MANAGEMENT_KEY", e.key());
    }

    @Test
    void requiresTheManagementKeySecret()
    {
        assertEquals(Set.of("OPENROUTER_MANAGEMENT_KEY"), asset(null, null).requiredSecretKeys());
    }

    @Test
    void settings_defaultToThePublicApi_whenTheHostGivesNone()
    {
        assertEquals(LLMOpenRouterSettings.DEFAULT, LLMOpenRouterModule.settings(services(Map.of(), List.of())));
    }

    @Test
    void settings_areTheModulesUnlessTheAssetSetsItsOwn()
    {
        LLMOpenRouterSettings settings = new LLMOpenRouterSettings("https://gateway.internal/openrouter", "http://proxy.internal:3128");
        LLMOpenRouterSettings given = LLMOpenRouterModule.settings(services(Map.of(), List.of(settings)));

        assertEquals(settings, asset(null, " ").resolvedSettings(given));
        assertEquals(new LLMOpenRouterSettings("https://gateway.internal/openrouter", "http://proxy.prod:3128"), asset(null, "http://proxy.prod:3128").resolvedSettings(given));
        assertEquals(new LLMOpenRouterSettings("https://openrouter.ai/api", "http://proxy.internal:3128"), asset("https://openrouter.ai/api", null).resolvedSettings(given));
    }

    private static WombatServices services(Map<String, String> environment, List<ModuleSettings> settings)
    {
        return new WombatServices(
            new EnvironmentSecretResolver(environment::get),
            new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
            TermResolver.DIRECT,
            settings
        );
    }

    private static LLMOpenRouterAsset asset(String apiUrl, String proxyUrl)
    {
        return new LLMOpenRouterAsset(
            AssetIdentity.of("a", "env", LLMOpenRouterModule.TYPE), apiUrl, proxyUrl, SecretKey.of("OPENROUTER_MANAGEMENT_KEY"),
            new LLMOpenRouterProfile(FRANCE, null, null, null)
        );
    }
}
