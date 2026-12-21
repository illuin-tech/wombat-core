package tech.illuin.wombat.module.kubernetes_api.profile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tech.illuin.wombat.core.activity.commons.Country;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CloudRegionTest
{
    @ParameterizedTest(name = "{0} is in {1}")
    @CsvSource({
        "eu-west-3, FRA",
        "us-east-1, USA",
        "europe-west9, FRA",
        "europe-west4, NLD",
        "francecentral, FRA",
        "westeurope, NLD",
        "fr-par, FRA",
        "GRA7, FRA",
        "gra11, FRA",
        "BHS5, CAN",
        "DE1, DEU",
        "EU-WEST-PAR, FRA",
    })
    void aKnownRegionTellsItsCountry(String region, String alpha3)
    {
        assertEquals(Optional.of(Country.ofAlpha3(alpha3)), CloudRegion.country(region));
    }

    @Test
    void anUnknownRegionTellsNoCountry()
    {
        assertEquals(Optional.empty(), CloudRegion.country("moon-base-1"));
        assertEquals(Optional.empty(), CloudRegion.country(""));
        assertEquals(Optional.empty(), CloudRegion.country(null));
    }

    @Test
    void theRegionLabelWinsOverTheLegacyOne()
    {
        assertEquals(Optional.of("eu-west-3"), CloudPlacement.region(Map.of(
            CloudPlacement.REGION_LABEL, "eu-west-3",
            CloudPlacement.LEGACY_REGION_LABEL, "eu-central-1"
        )));
        assertEquals(Optional.of("eu-central-1"), CloudPlacement.region(Map.of(CloudPlacement.LEGACY_REGION_LABEL, "eu-central-1")));
        assertEquals(Optional.empty(), CloudPlacement.region(Map.of()));
    }
}
