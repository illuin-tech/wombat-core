package tech.illuin.wombat.module.llm_prometheus;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.secret.SecretKey;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LLMPrometheusSettingsTest
{
    @Test
    void anAnonymousAssetNeedsNoSecret()
    {
        LLMPrometheusSettings settings = settings(null, null);

        assertFalse(settings.usesBasicAuth());
        assertEquals(Set.of(), settings.requiredSecretKeys());
    }

    @Test
    void aBasicAuthAssetDeclaresTheVariableItNeeds()
    {
        LLMPrometheusSettings settings = settings("user", "PROM_PASSWORD");

        assertTrue(settings.usesBasicAuth());
        assertEquals(Set.of("PROM_PASSWORD"), settings.requiredSecretKeys());
    }

    @Test
    void aUsernameWithoutAPasswordVariableIsRejected()
    {
        // Nothing downstream could resolve a credential for this asset, so the configuration is wrong however the
        // environment is set — surfacing it at startup beats an empty password reaching Prometheus.
        LLMPrometheusSettings settings = settings("user", "  ");
        IllegalStateException e = assertThrows(IllegalStateException.class, settings::requiredSecretKeys);

        assertTrue(e.getMessage().contains("password-key"), e.getMessage());
    }

    private static LLMPrometheusSettings settings(String username, String passwordEnv)
    {
        return new LLMPrometheusSettings("http://prometheus", null, username, SecretKey.of(passwordEnv), Period.ZERO);
    }
}
