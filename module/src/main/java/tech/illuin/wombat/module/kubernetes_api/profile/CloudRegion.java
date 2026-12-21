package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.activity.commons.Country;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Tells the country of a cloud region, as the managed Kubernetes offers name it in their nodes'
 * {@code topology.kubernetes.io/region} label: the electricity mix of the use phase depends on it.
 */
public final class CloudRegion
{
    private static final Map<String, Country> REGIONS = new HashMap<>();
    /** OVHcloud numbers its regions after their datacenter's code, e.g. {@code GRA7} or {@code SBG5}. */
    private static final Map<String, Country> OVHCLOUD_DATACENTERS = new HashMap<>();

    static {
        /* AWS */
        regions(Country.US, "us-east-1", "us-east-2", "us-west-1", "us-west-2", "us-gov-east-1", "us-gov-west-1");
        regions(Country.CANADA, "ca-central-1", "ca-west-1");
        regions(Country.ofAlpha2("MX"), "mx-central-1");
        regions(Country.BRAZIL, "sa-east-1");
        regions(Country.IRELAND, "eu-west-1");
        regions(Country.UK, "eu-west-2");
        regions(Country.FRANCE, "eu-west-3");
        regions(Country.GERMANY, "eu-central-1");
        regions(Country.SWITZERLAND, "eu-central-2");
        regions(Country.ITALY, "eu-south-1");
        regions(Country.SPAIN, "eu-south-2");
        regions(Country.SWEDEN, "eu-north-1");
        regions(Country.SOUTH_AFRICA, "af-south-1");
        regions(Country.ISRAEL, "il-central-1");
        regions(Country.ofAlpha2("BH"), "me-south-1");
        regions(Country.UAE, "me-central-1");
        regions(Country.HONG_KONG, "ap-east-1");
        regions(Country.INDIA, "ap-south-1", "ap-south-2");
        regions(Country.SINGAPORE, "ap-southeast-1");
        regions(Country.AUSTRALIA, "ap-southeast-2", "ap-southeast-4");
        regions(Country.INDONESIA, "ap-southeast-3");
        regions(Country.ofAlpha2("MY"), "ap-southeast-5");
        regions(Country.ofAlpha2("TH"), "ap-southeast-7");
        regions(Country.JAPAN, "ap-northeast-1", "ap-northeast-3");
        regions(Country.SOUTH_KOREA, "ap-northeast-2");

        /* Google Cloud */
        regions(Country.US, "us-central1", "us-east1", "us-east4", "us-east5", "us-south1", "us-west1", "us-west2", "us-west3", "us-west4");
        regions(Country.CANADA, "northamerica-northeast1", "northamerica-northeast2");
        regions(Country.ofAlpha2("MX"), "northamerica-south1");
        regions(Country.BRAZIL, "southamerica-east1");
        regions(Country.CHILE, "southamerica-west1");
        regions(Country.BELGIUM, "europe-west1");
        regions(Country.UK, "europe-west2");
        regions(Country.GERMANY, "europe-west3", "europe-west10");
        regions(Country.NETHERLANDS, "europe-west4");
        regions(Country.SWITZERLAND, "europe-west6");
        regions(Country.ITALY, "europe-west8", "europe-west12");
        regions(Country.FRANCE, "europe-west9");
        regions(Country.FINLAND, "europe-north1");
        regions(Country.SWEDEN, "europe-north2");
        regions(Country.POLAND, "europe-central2");
        regions(Country.SPAIN, "europe-southwest1");
        regions(Country.SOUTH_AFRICA, "africa-south1");
        regions(Country.ISRAEL, "me-west1");
        regions(Country.QATAR, "me-central1");
        regions(Country.SAUDI_ARABIA, "me-central2");
        regions(Country.TAIWAN, "asia-east1");
        regions(Country.HONG_KONG, "asia-east2");
        regions(Country.JAPAN, "asia-northeast1", "asia-northeast2");
        regions(Country.SOUTH_KOREA, "asia-northeast3");
        regions(Country.INDIA, "asia-south1", "asia-south2");
        regions(Country.SINGAPORE, "asia-southeast1");
        regions(Country.INDONESIA, "asia-southeast2");
        regions(Country.AUSTRALIA, "australia-southeast1", "australia-southeast2");

        /* Azure */
        regions(Country.US, "eastus", "eastus2", "centralus", "northcentralus", "southcentralus", "westcentralus", "westus", "westus2", "westus3");
        regions(Country.CANADA, "canadacentral", "canadaeast");
        regions(Country.ofAlpha2("MX"), "mexicocentral");
        regions(Country.BRAZIL, "brazilsouth", "brazilsoutheast");
        regions(Country.IRELAND, "northeurope");
        regions(Country.NETHERLANDS, "westeurope");
        regions(Country.UK, "uksouth", "ukwest");
        regions(Country.FRANCE, "francecentral", "francesouth");
        regions(Country.GERMANY, "germanywestcentral", "germanynorth");
        regions(Country.SWITZERLAND, "switzerlandnorth", "switzerlandwest");
        regions(Country.ofAlpha2("NO"), "norwayeast", "norwaywest");
        regions(Country.SWEDEN, "swedencentral", "swedensouth");
        regions(Country.POLAND, "polandcentral");
        regions(Country.ITALY, "italynorth");
        regions(Country.SPAIN, "spaincentral");
        regions(Country.ofAlpha2("AT"), "austriaeast");
        regions(Country.SOUTH_AFRICA, "southafricanorth", "southafricawest");
        regions(Country.ISRAEL, "israelcentral");
        regions(Country.QATAR, "qatarcentral");
        regions(Country.UAE, "uaenorth", "uaecentral");
        regions(Country.HONG_KONG, "eastasia");
        regions(Country.SINGAPORE, "southeastasia");
        regions(Country.JAPAN, "japaneast", "japanwest");
        regions(Country.SOUTH_KOREA, "koreacentral", "koreasouth");
        regions(Country.INDIA, "centralindia", "southindia", "westindia");
        regions(Country.INDONESIA, "indonesiacentral");
        regions(Country.ofAlpha2("MY"), "malaysiawest");
        regions(Country.AUSTRALIA, "australiaeast", "australiasoutheast", "australiacentral", "australiacentral2");
        regions(Country.ofAlpha2("NZ"), "newzealandnorth");

        /* Scaleway */
        regions(Country.FRANCE, "fr-par");
        regions(Country.NETHERLANDS, "nl-ams");
        regions(Country.POLAND, "pl-waw");

        /* OVHcloud */
        regions(Country.FRANCE, "eu-west-par", "eu-west-gra", "eu-west-sbg", "eu-west-rbx");
        regions(Country.ITALY, "eu-south-mil");
        regions(Country.US, "us-east-va", "us-east-va-1", "us-west-or", "us-west-or-1");
        regions(Country.CANADA, "ca-east-tor", "ca-east-bhs");
        datacenters(Country.FRANCE, "gra", "sbg", "rbx");
        datacenters(Country.CANADA, "bhs");
        datacenters(Country.GERMANY, "de");
        datacenters(Country.UK, "uk");
        datacenters(Country.POLAND, "waw");
        datacenters(Country.SINGAPORE, "sgp");
        datacenters(Country.AUSTRALIA, "syd");
        datacenters(Country.INDIA, "ynm");
    }

    private CloudRegion() {}

    /**
     * @return the country of a region, e.g. {@code eu-west-3}, {@code europe-west9}, {@code francecentral},
     *     {@code fr-par} or {@code GRA7}, empty when unknown
     */
    public static Optional<Country> country(String region)
    {
        if (region == null || region.isBlank())
            return Optional.empty();

        String key = region.strip().toLowerCase(Locale.ROOT);
        Country country = REGIONS.get(key);
        if (country != null)
            return Optional.of(country);
        return Optional.ofNullable(OVHCLOUD_DATACENTERS.get(key.replaceFirst("\\d+$", "")));
    }

    private static void regions(Country country, String... names)
    {
        for (String name : names)
            REGIONS.put(name, country);
    }

    private static void datacenters(Country country, String... codes)
    {
        for (String code : codes)
            OVHCLOUD_DATACENTERS.put(code, country);
    }
}
