package tech.illuin.wombat.module.scaphandre;

import tech.illuin.wombat.module.ConfigurationConvention;
import tech.illuin.wombat.core.asset.configuration.NamespacesConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidTypeIdException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScaphandreAssetTest
{
    @Test
    void omittedSettingsTakeTheirDefaults()
    {
        ScaphandreAsset asset = ScaphandreModuleTest.asset(null, null);
        ScaphandreAsset omitted = new ScaphandreAsset(asset.identity(), "http://prometheus", null, null, null, null, null, null, null, null);

        assertEquals(Set.of(), asset.namespaces());
        assertEquals(ScaphandreAsset.PowerMode.WITH_HOST_SHARE, asset.powerMode());
        assertSame(ScaphandreInferredProfile.DEFAULT, omitted.profile());
    }

    @Test
    void itsConfigurationIsTheNamespacesItsProfileIsInferredFrom()
    {
        assertEquals(new NamespacesConfiguration(Set.of()), ScaphandreModuleTest.asset(null, null).configuration());
        ConfigurationConvention.assertNamedAfterItsFields(ScaphandreModuleTest.asset(null, null));
    }

    /* There is no cloud profile to default to, as kubernetes-api's untyped profiles do */
    @Test
    void aProfileWithoutTypeIsRejected()
    {
        ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();

        assertThrows(InvalidTypeIdException.class, () -> mapper.readValue("{\"location\": \"FRA\", \"lifespan\": \"5y\"}", ScaphandreServerProfile.class));
    }

    @Test
    void aBasicAuthAssetDeclaresTheVariableItNeeds()
    {
        assertEquals(Set.of(), ScaphandreModuleTest.asset(null, null).requiredSecretKeys());
        assertEquals(Set.of("PROM_PASSWORD"), ScaphandreModuleTest.asset("user", "PROM_PASSWORD").requiredSecretKeys());
        IllegalStateException e = assertThrows(IllegalStateException.class, ScaphandreModuleTest.asset("user", "  ")::requiredSecretKeys);
        assertTrue(e.getMessage().contains("password-key"), e.getMessage());
    }
}
