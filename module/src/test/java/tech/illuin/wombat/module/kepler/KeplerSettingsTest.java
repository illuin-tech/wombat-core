package tech.illuin.wombat.module.kepler;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.SecretKey;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeplerSettingsTest
{
    @Test
    void omittedSettingsTakeTheirDefaults()
    {
        KeplerSettings settings = settings(null, null, null);

        assertEquals(Set.of(), settings.namespaces());
        assertEquals(Set.of("package", "dram"), settings.zones());
        assertEquals(KeplerSettings.PowerMode.REPORTED, settings.powerMode());
    }

    @Test
    void zonesOfTheSameReadingAreRejected()
    {
        assertThrows(IllegalArgumentException.class, () -> settings(Set.of("psys", "dram")));
        assertThrows(IllegalArgumentException.class, () -> settings(Set.of("package", "core")));
        assertThrows(IllegalArgumentException.class, () -> settings(Set.of("package", "uncore")));
        // Parts of the package, without it
        assertEquals(Set.of("core", "uncore", "dram"), settings(Set.of("core", "uncore", "dram")).zones());
        assertEquals(Set.of("psys"), settings(Set.of("psys")).zones());
    }

    /* There is no cloud profile to default to, as kubernetes-api's untyped profiles do */
    @Test
    void aProfileWithoutTypeIsRejected()
    {
        ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().findAndAddModules().build();

        assertThrows(InvalidTypeIdException.class, () -> mapper.readValue("{\"location\": \"FRA\", \"lifespan\": \"5y\"}", KeplerServerProfile.class));
    }

    @Test
    void basicAuthSettingsDeclareTheVariableTheyNeed()
    {
        assertEquals(Set.of(), settings(null, null, null).requiredSecretKeys());
        assertEquals(Set.of("PROM_PASSWORD"), settings("user", "PROM_PASSWORD", null).requiredSecretKeys());
    }

    @Test
    void aUsernameWithoutAPasswordVariableIsRejected()
    {
        KeplerSettings settings = settings("user", "  ", null);
        IllegalStateException e = assertThrows(IllegalStateException.class, settings::requiredSecretKeys);

        assertTrue(e.getMessage().contains("password-key"), e.getMessage());
    }

    private static KeplerSettings settings(Set<String> zones)
    {
        return settings(null, null, zones);
    }

    private static KeplerSettings settings(String username, String passwordKey, Set<String> zones)
    {
        return new KeplerSettings("http://prometheus", null, username, passwordKey == null ? null : SecretKey.of(passwordKey), null, null, zones, null, null);
    }
}
