package tech.illuin.wombat.module.kubernetes_api;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KubernetesAPISettingsTest
{
    private static final ObjectMapper JSON = JsonMapper.builderWithJackson2Defaults().findAndAddModules().build();
    private static final ObjectMapper YAML = YAMLMapper.builder().configureForJackson2().findAndAddModules().propertyNamingStrategy(PropertyNamingStrategies.KEBAB_CASE).build();

    @Test
    void settingsDeclareTheKubeconfigTheyNeed()
    {
        assertEquals(Set.of("KUBECONFIG_PROD"), settings("KUBECONFIG_PROD").requiredSecretKeys());
    }

    @Test
    void settingsWithoutAuthAreRejected()
    {
        // Assets persisted with a kubeconfig path load without a key: surfacing it at startup beats a failing source.
        KubernetesAPISettings settings = withAuth(null);
        IllegalStateException e = assertThrows(IllegalStateException.class, settings::requiredSecretKeys);
        assertTrue(e.getMessage().contains("auth"), e.getMessage());
    }

    @Test
    void aServiceAccountNeedsNoSecret()
    {
        assertEquals(Set.of(), withAuth(new KubernetesAPIServiceAccountAuth()).requiredSecretKeys());
    }

    /* The app validates what its API receives: settings without auth, or a kubeconfig auth without key, cannot be polled. */
    @Test
    void settingsWithoutAuthAreInvalid()
    {
        try (ValidatorFactory factory = Validation.byDefaultProvider().configure().messageInterpolator(new ParameterMessageInterpolator()).buildValidatorFactory())
        {
            Validator validator = factory.getValidator();
            assertEquals(1, validator.validate(withAuth(null)).size());
            assertEquals(1, validator.validate(withAuth(new KubernetesAPIKubeconfigAuth(null))).size());
            assertEquals(Set.of(), validator.validate(settings("KUBECONFIG_PROD")));
            assertEquals(Set.of(), validator.validate(withAuth(new KubernetesAPIServiceAccountAuth())));
        }
    }

    @Test
    void theAuthIsRead()
    {
        assertEquals(
            new KubernetesAPIKubeconfigAuth(SecretKey.of("KUBECONFIG_PROD"), Optional.of("prod")),
            JSON.readValue("{\"auth\": {\"type\": \"kubeconfig\", \"key\": \"KUBECONFIG_PROD\", \"context\": \"prod\"}}", KubernetesAPISettings.class).auth()
        );
        assertEquals(new KubernetesAPIServiceAccountAuth(), YAML.readValue("""
            auth:
              type: service-account
            """, KubernetesAPISettings.class).auth()
        );
    }

    @Test
    void theAuthIsWritten()
    {
        JsonNode json = JSON.valueToTree(settings("KUBECONFIG_PROD"));
        JsonNode yaml = YAML.valueToTree(settings("KUBECONFIG_PROD"));

        assertEquals("kubeconfig", json.at("/auth/type").asString());
        assertEquals("KUBECONFIG_PROD", json.at("/auth/key").asString());
        assertFalse(json.has("kubeconfigKey") || json.has("context"), json.toString());
        assertTrue(json.has("readTimeout") && yaml.has("read-timeout"), json + " " + yaml);
        assertFalse(yaml.has("kubeconfig-key") || yaml.has("context") || yaml.has("readTimeout"), yaml.toString());
    }

    @Test
    void omittedNamespacesMeanEveryNamespace()
    {
        assertEquals(Set.of(), settings("KUBECONFIG_PROD").namespaces());
    }

    private static KubernetesAPISettings withAuth(KubernetesAPIAuth auth)
    {
        return new KubernetesAPISettings(auth, null, Optional.empty(), Period.ZERO);
    }

    private static KubernetesAPISettings settings(String kubeconfigKey)
    {
        return new KubernetesAPISettings(SecretKey.of(kubeconfigKey), null, Optional.empty(), Optional.empty(), Period.ZERO);
    }
}
