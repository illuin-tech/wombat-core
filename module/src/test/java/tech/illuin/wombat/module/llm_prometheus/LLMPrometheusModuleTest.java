package tech.illuin.wombat.module.llm_prometheus;

import tech.illuin.wombat.core.asset.Asset;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.llm_prometheus.source.LLMPrometheusSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static org.mockito.Mockito.mock;

public class LLMPrometheusModuleTest
{
    private final LLMPrometheusModule module = new LLMPrometheusModule();

    @Test
    void declaresThePrometheusLLMAssetType()
    {
        assertEquals(LLMPrometheusModule.TYPE, this.module.type());
        assertEquals(Optional.of(LLMPrometheusProfile.class), this.module.profileClass());
        assertEquals(Optional.of(LLMPrometheusSettings.class), this.module.settingsClass());
    }

    @Test
    void providesAPrometheusSource()
    {
        // Building the client does not dial Prometheus.
        Optional<ProcessorFactory<WombatSource>> factory = this.module.source();
        assertTrue(factory.isPresent());
        assertInstanceOf(LLMPrometheusSource.class, factory.get().create(services(Map.of()), asset(null, null)));
    }

    @Test
    void sourcingABasicAuthAssetFailsWhenItsVariableIsUnset()
    {
        // Proves the module builds its clients from the services' resolver: the credential is read from the
        // environment at source creation, never from the asset the reconciler persisted.
        ProcessorFactory<WombatSource> factory = this.module.source().orElseThrow();
        MissingSecretException e = assertThrows(MissingSecretException.class, () -> factory.create(services(Map.of()), asset("user", "PROM_PASSWORD")));

        assertEquals("PROM_PASSWORD", e.key());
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

    private static Asset asset(String username, String passwordEnv)
    {
        return Asset.of(AssetIdentity.of("p", "env", LLMPrometheusModule.TYPE), LLMPrometheusModule.TYPE, new LLMPrometheusProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, new LLMPrometheusProfile.DynamicProfile("q")), new LLMPrometheusSettings("http://prometheus", null, username, SecretKey.of(passwordEnv), Period.ZERO));
    }
}
