package tech.illuin.wombat.module.kepler;

import tech.illuin.wombat.core.asset.Asset;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.kepler.profile.KeplerProfileResolver;
import tech.illuin.wombat.module.kepler.source.KeplerSource;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class KeplerModuleTest
{
    private final KeplerModule module = new KeplerModule();

    @Test
    void declaresTheKeplerAssetType()
    {
        assertEquals(KeplerModule.TYPE, this.module.type());
        assertEquals(Optional.of(KeplerServerProfile.class), this.module.profileClass());
        assertEquals(Optional.of(KeplerSettings.class), this.module.settingsClass());
    }

    @Test
    void providesAKeplerSource()
    {
        // Building the client does not dial Prometheus.
        Optional<ProcessorFactory<WombatSource>> factory = this.module.source();
        assertTrue(factory.isPresent());
        assertInstanceOf(KeplerSource.class, factory.get().create(services(Map.of()), asset(null, null)));
        assertTrue(this.module.activityResolver().isEmpty());
        assertTrue(this.module.impactResolver().isEmpty());
    }

    @Test
    void providesAKeplerProfileResolver()
    {
        // Building the client does not dial Prometheus.
        assertInstanceOf(KeplerProfileResolver.class, this.module.profileResolver().orElseThrow().create(services(Map.of()), asset(null, null)));
    }

    @Test
    void sourcingABasicAuthAssetFailsWhenItsVariableIsUnset()
    {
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

    static Asset asset(String username, String passwordEnv)
    {
        return Asset.of(AssetIdentity.of("cluster", "env", KeplerModule.TYPE), KeplerModule.TYPE, new KeplerBareServerProfile(Country.FRANCE, Lifetime.ofYears(5), new BareServerProfile.CPU(2, 24, 2, null), new BareServerProfile.RAM(8, 32), null, null, null, 1), new KeplerSettings("http://prometheus", null, username, SecretKey.of(passwordEnv), null, null, null, null, Period.ZERO));
    }
}
