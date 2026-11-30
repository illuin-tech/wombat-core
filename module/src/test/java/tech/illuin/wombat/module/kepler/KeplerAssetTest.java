package tech.illuin.wombat.module.kepler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidTypeIdException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.module.kepler.profile.KeplerInferredServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeplerAssetTest
{
    @Test
    void omittedSettingsTakeTheirDefaults()
    {
        KeplerAsset asset = KeplerModuleTest.asset(null, null);

        assertEquals(Set.of(), asset.namespaces());
        assertEquals(Set.of("package", "dram"), asset.zones());
        assertEquals(KeplerAsset.PowerMode.REPORTED, asset.powerMode());
    }

    @Test
    void zonesOfTheSameReadingAreRejected()
    {
        assertThrows(IllegalArgumentException.class, () -> asset(Set.of("psys", "dram")));
        assertThrows(IllegalArgumentException.class, () -> asset(Set.of("package", "core")));
        assertThrows(IllegalArgumentException.class, () -> asset(Set.of("package", "uncore")));
        // Parts of the package, without it
        assertEquals(Set.of("core", "uncore", "dram"), asset(Set.of("core", "uncore", "dram")).zones());
        assertEquals(Set.of("psys"), asset(Set.of("psys")).zones());
    }

    @Test
    void anOmittedProfileIsInferred()
    {
        KeplerAsset omitted = new KeplerAsset(KeplerModuleTest.asset(null, null).identity(), "http://prometheus", null, null, null, null, null, null, null, null, null);

        assertSame(KeplerInferredProfile.DEFAULT, omitted.profile());
    }

    @Test
    void anInferredServerBecomesTheBareServerItDescribes()
    {
        BareServerProfile.CPU cpu = new BareServerProfile.CPU(2, 24, 2, "Intel Xeon Gold 6342");
        BareServerProfile.GPU gpu = new BareServerProfile.GPU(2, "NVIDIA A100");
        KeplerInferredServerProfile inferred = new KeplerInferredServerProfile(
            Country.FRANCE, Lifetime.ofYears(5), cpu, new BareServerProfile.RAM(1, 256), gpu, 3, KubernetesProfileOrigin.NODES, List.of()
        );

        KeplerServerProfile patched = KeplerModuleTest.asset(null, null).withProfile(inferred).profile();

        assertEquals(new KeplerBareServerProfile(Country.FRANCE, Lifetime.ofYears(5), cpu, new BareServerProfile.RAM(1, 256), null, null, gpu), patched);
    }

    /* There is no cloud profile to default to, as kubernetes-api's untyped profiles do */
    @Test
    void aProfileWithoutTypeIsRejected()
    {
        ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();

        assertThrows(InvalidTypeIdException.class, () -> mapper.readValue("{\"location\": \"FRA\", \"lifespan\": \"5y\"}", KeplerServerProfile.class));
    }

    @Test
    void aBasicAuthAssetDeclaresTheVariableItNeeds()
    {
        assertEquals(Set.of(), KeplerModuleTest.asset(null, null).requiredSecretKeys());
        assertEquals(Set.of("PROM_PASSWORD"), KeplerModuleTest.asset("user", "PROM_PASSWORD").requiredSecretKeys());
    }

    @Test
    void aUsernameWithoutAPasswordVariableIsRejected()
    {
        KeplerAsset asset = KeplerModuleTest.asset("user", "  ");
        IllegalStateException e = assertThrows(IllegalStateException.class, asset::requiredSecretKeys);

        assertTrue(e.getMessage().contains("password-key"), e.getMessage());
    }

    private static KeplerAsset asset(Set<String> zones)
    {
        return new KeplerAsset(KeplerModuleTest.asset(null, null).identity(), "http://prometheus", null, null, null, null, null, zones, null, null, null);
    }
}
