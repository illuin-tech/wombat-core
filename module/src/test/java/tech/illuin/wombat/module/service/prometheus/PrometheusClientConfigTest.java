package tech.illuin.wombat.module.service.prometheus;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusSettings;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PrometheusClientConfigTest
{
    @Test
    void buildsAClientWithoutAuthentication()
    {
        PrometheusClient client = PrometheusClientConfig.create(settings("p", null, null), secrets(Map.of()));
        assertNotNull(client);
    }

    @Test
    void readsTheBasicAuthPasswordFromTheDeclaredVariable()
    {
        PrometheusClient client = PrometheusClientConfig.create(settings("p", "user", "PROM_PASSWORD"), secrets(Map.of(EnvironmentSecretResolver.PREFIX + "PROM_PASSWORD", "s3cret")));
        assertNotNull(client);
    }

    @Test
    void failsRatherThanAuthenticatingWithABlankPassword()
    {
        // create() runs at source creation, so an unset variable fails the source rather than producing a client
        // that would 401 on every scrape.
        SecretResolver secrets = secrets(Map.of());
        MissingSecretException e = assertThrows(MissingSecretException.class, () -> PrometheusClientConfig.create(settings("p", "user", "PROM_PASSWORD"), secrets));

        assertEquals("PROM_PASSWORD", e.key());
    }

    private static SecretResolver secrets(Map<String, String> environment)
    {
        return new EnvironmentSecretResolver(environment::get);
    }

    private static LLMPrometheusSettings settings(String id, String username, String passwordEnv)
    {
        return new LLMPrometheusSettings("http://prometheus", null, username, SecretKey.of(passwordEnv), Period.ZERO);
    }
}
