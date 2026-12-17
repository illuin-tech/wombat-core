package tech.illuin.wombat.module.scaphandre;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.SecretKey;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScaphandreSettingsTest
{
    @Test
    void omittedSettingsTakeTheirDefaults()
    {
        ScaphandreSettings settings = settings(null, null);

        assertEquals(Set.of(), settings.namespaces());
        assertEquals(ScaphandreSettings.PowerMode.WITH_HOST_SHARE, settings.powerMode());
    }

    /* There is no cloud profile to default to, as kubernetes-api's untyped profiles do */
    @Test
    void aProfileWithoutTypeIsRejected()
    {
        ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().findAndAddModules().build();

        assertThrows(InvalidTypeIdException.class, () -> mapper.readValue("{\"location\": \"FRA\", \"lifespan\": \"5y\"}", ScaphandreServerProfile.class));
    }

    @Test
    void basicAuthSettingsDeclareTheVariableTheyNeed()
    {
        assertEquals(Set.of(), settings(null, null).requiredSecretKeys());
        assertEquals(Set.of("PROM_PASSWORD"), settings("user", "PROM_PASSWORD").requiredSecretKeys());
        IllegalStateException e = assertThrows(IllegalStateException.class, settings("user", "  ")::requiredSecretKeys);
        assertTrue(e.getMessage().contains("password-key"), e.getMessage());
    }

    private static ScaphandreSettings settings(String username, String passwordKey)
    {
        return new ScaphandreSettings("http://prometheus", null, username, passwordKey == null ? null : SecretKey.of(passwordKey), null, null, null, null);
    }
}
