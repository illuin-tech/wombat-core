package tech.illuin.wombat.module.llm_openai;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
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

import java.util.List;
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
        assertEquals(Optional.of(LLMOpenAIAsset.class), this.module.assetClass());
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
        assertEquals(Set.of("OPENAI_ADMIN_KEY"), asset().requiredSecretKeys());
        ProcessorFactory<WombatActivityResolver> factory = this.module.activityResolver().orElseThrow();
        MissingSecretException e = assertThrows(MissingSecretException.class, () -> factory.create(services(Map.of()), asset()));
        assertEquals("OPENAI_ADMIN_KEY", e.key());
    }

    @Test
    void defaultsToThePublicApiUrlAndLocation()
    {
        assertEquals(LLMOpenAIAsset.DEFAULT_API_URL, asset().resolvedApiUrl());
        assertEquals(tech.illuin.wombat.core.activity.commons.Country.US, asset().profile().location());
    }

    private static LLMOpenAIAsset asset()
    {
        return new LLMOpenAIAsset(
            AssetIdentity.of("openai", "env", LLMOpenAIModule.TYPE), null, null, SecretKey.of("OPENAI_ADMIN_KEY"),
            new LLMOpenAIProfile(null, null, null, null)
        );
    }

    private static WombatServices services(Map<String, String> environment)
    {
        return new WombatServices(
            new EnvironmentSecretResolver(environment::get),
            new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
            TermResolver.DIRECT,
            List.of()
        );
    }
}
