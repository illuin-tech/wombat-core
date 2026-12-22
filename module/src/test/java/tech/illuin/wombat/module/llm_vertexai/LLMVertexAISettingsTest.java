package tech.illuin.wombat.module.llm_vertexai;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.SecretKey;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LLMVertexAISettingsTest
{
    @Test
    void anAssetRelyingOnApplicationDefaultCredentialsNeedsNoSecret()
    {
        LLMVertexAISettings settings = settings(null);

        assertFalse(settings.usesServiceAccountKey());
        assertEquals(Set.of(), settings.requiredSecretKeys());
    }

    @Test
    void aBlankCredentialsKeyIsTreatedAsAbsent()
    {
        LLMVertexAISettings settings = settings("  ");

        assertFalse(settings.usesServiceAccountKey());
        assertEquals(Set.of(), settings.requiredSecretKeys());
    }

    @Test
    void aServiceAccountAssetDeclaresTheVariableItNeeds()
    {
        LLMVertexAISettings settings = settings("GOOGLE_SA_KEY");

        assertTrue(settings.usesServiceAccountKey());
        assertEquals(Set.of("GOOGLE_SA_KEY"), settings.requiredSecretKeys());
    }

    private static LLMVertexAISettings settings(String credentialsKey)
    {
        return new LLMVertexAISettings("https://monitoring.googleapis.com", "projects/my-project", SecretKey.of(credentialsKey));
    }
}
