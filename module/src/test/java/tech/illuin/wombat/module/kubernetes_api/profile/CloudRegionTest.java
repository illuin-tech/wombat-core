package tech.illuin.wombat.module.kubernetes_api.profile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CloudRegionTest
{
    @ParameterizedTest(name = "{1} of {0} is in {2}")
    @CsvSource({
        "aws, eu-west-3, FRA",
        "aws, us-east-1, USA",
        "aws, ap-east-2, TWN",
        "aws, ap-southeast-6, NZL",
        "aws, mx-central-1, MEX",
        "gcp, europe-west9, FRA",
        "gcp, europe-west4, NLD",
        "azure, francecentral, FRA",
        "azure, westeurope, NLD",
        "azure, norwayeast, NOR",
        "scaleway, fr-par, FRA",
        "ovhcloud, GRA7, FRA",
        "ovhcloud, gra11, FRA",
        "ovhcloud, BHS5, CAN",
        "ovhcloud, DE1, DEU",
        "ovhcloud, EU-WEST-PAR, FRA",
    })
    void aKnownRegionTellsItsCountry(String provider, String region, String alpha3)
    {
        assertEquals(Optional.of(Country.ofAlpha3(alpha3)), CloudRegion.country(ServerProviderId.of(provider), region));
    }

    @Test
    void aRegionIsOnlyLookedUpAmongTheProvidersOwn()
    {
        assertEquals(Optional.empty(), CloudRegion.country(CloudProvider.gcp.term(), "eu-west-3"));
        assertEquals(Optional.empty(), CloudRegion.country(CloudProvider.aws.term(), "GRA7"));
    }

    @Test
    void aRegionOfAnUnknownProviderIsLookedUpAmongEveryProvider()
    {
        assertEquals(Optional.of(Country.FRANCE), CloudRegion.country(null, "eu-west-3"));
        assertEquals(Optional.of(Country.FRANCE), CloudRegion.country(null, "GRA7"));
        assertEquals(Optional.of(Country.FRANCE), CloudRegion.country(ServerProviderId.of("hetzner"), "fr-par"));
    }

    @Test
    void anUnknownRegionTellsNoCountry()
    {
        assertEquals(Optional.empty(), CloudRegion.country(CloudProvider.aws.term(), "moon-base-1"));
        assertEquals(Optional.empty(), CloudRegion.country(null, "moon-base-1"));
        assertEquals(Optional.empty(), CloudRegion.country(null, ""));
        assertEquals(Optional.empty(), CloudRegion.country(null, null));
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
