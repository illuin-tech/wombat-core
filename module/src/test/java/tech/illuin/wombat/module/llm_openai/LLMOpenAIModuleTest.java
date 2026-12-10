package tech.illuin.wombat.module.llm_openai;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.module.llm_openai.activity.LLMOpenAIActivityResolver;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class LLMOpenAIModuleTest
{
    private final LLMOpenAIModule module = new LLMOpenAIModule();

    @Test
    void declaresOpenAIAssetTypeAndResolver()
    {
        assertEquals(LLMOpenAIModule.TYPE, this.module.type());
        assertEquals(Optional.of(LLMOpenAIProfile.class), this.module.profileClass());
        assertEquals(Optional.of(LLMOpenAISettings.class), this.module.settingsClass());
        Optional<ProcessorFactory<WombatActivityResolver>> factory = this.module.activityResolver();
        assertTrue(factory.isPresent());
        assertInstanceOf(LLMOpenAIActivityResolver.class, factory.get().create(
            services(Map.of(EnvironmentSecretResolver.PREFIX + "OPENAI_ADMIN_KEY", "k")), asset()
        ));
        assertTrue(this.module.source().isEmpty());
    }

    @Test
    void requiresTheAdminKeySecret()
    {
        assertEquals(Set.of("OPENAI_ADMIN_KEY"), settings().requiredSecretKeys());
        ProcessorFactory<WombatActivityResolver> factory = this.module.activityResolver().orElseThrow();
        MissingSecretException e = assertThrows(MissingSecretException.class, () -> factory.create(services(Map.of()), asset()));
        assertEquals("OPENAI_ADMIN_KEY", e.key());
    }

    @Test
    void defaultsToThePublicApiUrlAndLocation()
    {
        assertEquals(LLMOpenAISettings.DEFAULT_API_URL, settings().resolvedApiUrl());
        assertEquals(tech.illuin.wombat.core.activity.commons.Country.US, new LLMOpenAIProfile(null, null, null, null).location());
    }

    private static Asset asset()
    {
        return Asset.of(AssetIdentity.of("openai", "env", LLMOpenAIModule.TYPE), LLMOpenAIModule.TYPE, new LLMOpenAIProfile(null, null, null, null), settings());
    }

    private static LLMOpenAISettings settings()
    {
        return new LLMOpenAISettings(null, null, SecretKey.of("OPENAI_ADMIN_KEY"));
    }

    private static WombatServices services(Map<String, String> environment)
    {
        return new WombatServices(
            new EnvironmentSecretResolver(environment::get),
            new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
            TermResolver.DIRECT,
            Map.of(),
            null
        );
    }
}
