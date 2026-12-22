package tech.illuin.wombat.module.llm_openrouter;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import tech.illuin.wombat.core.asset.Asset;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.Settings;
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
        assertEquals(Optional.of(LLMOpenRouterProfile.class), this.module.profileClass());
        assertEquals(Optional.of(LLMOpenRouterSettings.class), this.module.settingsClass());
    }

    @Test
    void providesAnActivityResolverAReferentialAndNoSource()
    {
        // Building the clients does not dial OpenRouter.
        ProcessorFactory<WombatActivityResolver> factory = this.module.activityResolver().orElseThrow();
        assertInstanceOf(LLMOpenRouterActivityResolver.class, factory.create(services(Map.of(EnvironmentSecretResolver.PREFIX + "OPENROUTER_MANAGEMENT_KEY", "k"), Map.of()), asset(null, null)));
        assertEquals(LLMOpenRouterModule.VOCABULARY, this.module.referential().orElseThrow().create(services(Map.of(), Map.of())).vocabulary());
        assertTrue(this.module.source().isEmpty());
    }

    @Test
    void creatingTheResolverFailsWhenTheManagementKeyIsUnset()
    {
        ProcessorFactory<WombatActivityResolver> factory = this.module.activityResolver().orElseThrow();
        MissingSecretException e = assertThrows(MissingSecretException.class, () -> factory.create(services(Map.of(), Map.of()), asset(null, null)));

        assertEquals("OPENROUTER_MANAGEMENT_KEY", e.key());
    }

    @Test
    void requiresTheManagementKeySecret()
    {
        assertEquals(Set.of("OPENROUTER_MANAGEMENT_KEY"), settings(null, null).requiredSecretKeys());
    }

    @Test
    void anAssetWithoutAManagementKeyIsInvalid()
    {
        Asset asset = Asset.of(AssetIdentity.of("a", "env", LLMOpenRouterModule.TYPE), LLMOpenRouterModule.TYPE, new LLMOpenRouterProfile(FRANCE, null, null, null), LLMOpenRouterSettings.DEFAULT);

        /* Messages without expressions: no Expression Language implementation needed */
        try (ValidatorFactory factory = Validation.byDefaultProvider().configure().messageInterpolator(new ParameterMessageInterpolator()).buildValidatorFactory())
        {
            assertEquals(List.of("settings.managementKey"), factory.getValidator().validate(asset).stream().map(violation -> violation.getPropertyPath().toString()).toList());
        }
    }

    @Test
    void settings_defaultToThePublicApi_whenTheHostGivesNone()
    {
        assertEquals(LLMOpenRouterSettings.DEFAULT, LLMOpenRouterModule.settings(services(Map.of(), Map.of())));
    }

    @Test
    void settings_areTheModulesUnlessTheAssetSetsItsOwn()
    {
        LLMOpenRouterSettings settings = new LLMOpenRouterSettings("https://gateway.internal/openrouter", "http://proxy.internal:3128");
        LLMOpenRouterSettings given = LLMOpenRouterModule.settings(services(Map.of(), Map.of(LLMOpenRouterModule.TYPE.name(), settings)));

        assertEquals(new LLMOpenRouterSettings("https://gateway.internal/openrouter", "http://proxy.internal:3128", KEY), settings(null, " ").over(given));
        assertEquals(new LLMOpenRouterSettings("https://gateway.internal/openrouter", "http://proxy.prod:3128", KEY), settings(null, "http://proxy.prod:3128").over(given));
        assertEquals(new LLMOpenRouterSettings("https://openrouter.ai/api", "http://proxy.internal:3128", KEY), settings("https://openrouter.ai/api", null).over(given));
    }

    private static WombatServices services(Map<String, String> environment, Map<String, Settings> settings)
    {
        return new WombatServices(
            new EnvironmentSecretResolver(environment::get),
            new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
            TermResolver.DIRECT,
            settings,
            null
        );
    }

    private static Asset asset(String apiUrl, String proxyUrl)
    {
        return Asset.of(AssetIdentity.of("a", "env", LLMOpenRouterModule.TYPE), LLMOpenRouterModule.TYPE, new LLMOpenRouterProfile(FRANCE, null, null, null), settings(apiUrl, proxyUrl));
    }

    private static LLMOpenRouterSettings settings(String apiUrl, String proxyUrl)
    {
        return new LLMOpenRouterSettings(apiUrl, proxyUrl, KEY);
    }

    private static final SecretKey KEY = SecretKey.of("OPENROUTER_MANAGEMENT_KEY");
}
