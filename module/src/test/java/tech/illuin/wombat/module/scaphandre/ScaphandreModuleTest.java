package tech.illuin.wombat.module.scaphandre;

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
import tech.illuin.wombat.module.scaphandre.profile.ScaphandreProfileResolver;
import tech.illuin.wombat.module.scaphandre.source.ScaphandreSource;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ScaphandreModuleTest
{
    private final ScaphandreModule module = new ScaphandreModule();

    @Test
    void declaresTheScaphandreAssetType()
    {
        assertEquals(ScaphandreModule.TYPE, this.module.type());
        assertEquals(Optional.of(ScaphandreServerProfile.class), this.module.profileClass());
        assertEquals(Optional.of(ScaphandreSettings.class), this.module.settingsClass());
    }

    @Test
    void providesASourceAndAProfileResolver()
    {
        // Building the clients does not dial Prometheus.
        assertInstanceOf(ScaphandreSource.class, this.module.source().orElseThrow().create(services(Map.of()), asset(null, null)));
        assertInstanceOf(ScaphandreProfileResolver.class, this.module.profileResolver().orElseThrow().create(services(Map.of()), asset(null, null)));
        assertTrue(this.module.activityResolver().isEmpty());
        assertTrue(this.module.impactResolver().isEmpty());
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
        return Asset.of(AssetIdentity.of("cluster", "env", ScaphandreModule.TYPE), ScaphandreModule.TYPE, new ScaphandreBareServerProfile(Country.FRANCE, Lifetime.ofYears(5), new BareServerProfile.CPU(2, 24, 2, null), new BareServerProfile.RAM(8, 32), null, null, null, 1), new ScaphandreSettings("http://prometheus", null, username, SecretKey.of(passwordEnv), null, null, null, Period.ZERO));
    }
}
