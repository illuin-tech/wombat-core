package tech.illuin.wombat.module.boavizta;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.boavizta.impact.BoaviztaEvaluationResolver;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class BoaviztaModuleTest
{
    private final BoaviztaModule module = new BoaviztaModule();

    @Test
    void servesTheKubernetesFamilyWithoutAnAssetType()
    {
        assertEquals(ServiceFamily.KUBERNETES_CONTAINER, this.module.type().family());
        assertTrue(this.module.profileClass().isEmpty());
        assertEquals(Optional.of(BoaviztaSettings.class), this.module.settingsClass());
    }

    @Test
    void providesTheBoaviztaImpactResolverWithItsDefaults()
    {
        // Building the client does not dial the API.
        ProcessorFactory<WombatEvaluationResolver> factory = this.module.impactResolver().orElseThrow();
        assertInstanceOf(BoaviztaEvaluationResolver.class, factory.create(services(Map.of()), mock(Asset.class)));
    }

    @Test
    void buildsItsClientFromTheSettingsInTheServices()
    {
        ProcessorFactory<WombatEvaluationResolver> factory = this.module.impactResolver().orElseThrow();
        WombatServices services = services(Map.of(BoaviztaModule.TYPE.name(), new BoaviztaSettings("http://boavizta:5000/v1/", "http://proxy.example.com")));

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> factory.create(services, mock(Asset.class)));
        assertTrue(e.getMessage().contains("http://proxy.example.com"), e.getMessage());
    }

    @Test
    void settings_fallBackToThePublicApi()
    {
        // The literal, as documented: the version is part of the URI.
        assertEquals("https://api.boavizta.org/v1/", BoaviztaSettings.DEFAULT.uri());
    }

    @Test
    void settings_assumeTheWorldUnlessGivenADefaultLocation()
    {
        assertSame(Country.WORLD, BoaviztaSettings.DEFAULT.defaultLocation());
        assertSame(Country.WORLD, new BoaviztaSettings("http://boavizta:5000/", null, null).defaultLocation());
        assertSame(Country.EUROPE, new BoaviztaSettings("http://boavizta:5000/", null, Country.EUROPE).defaultLocation());
    }

    @Test
    void settings_requireAUri()
    {
        // Settings given are complete: only a module given none falls back to the public API.
        assertThrows(NullPointerException.class, () -> new BoaviztaSettings(null, "http://proxy.example.com:3128"));
    }

    private static WombatServices services(Map<String, Settings> settings)
    {
        return new WombatServices(
            SecretResolver.standard(),
            new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
            TermResolver.DIRECT,
            settings,
            null
        );
    }
}
