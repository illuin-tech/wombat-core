package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tells the country of a cloud region, as the managed Kubernetes offers name it in their nodes'
 * {@code topology.kubernetes.io/region} label: the electricity mix of the use phase depends on it.
 * <p>
 * Regions are named per provider: a region is only looked up among the ones of the node's provider when it is known, and
 * among every provider's otherwise, where it only tells a country when all the providers naming it agree.
 */
public final class CloudRegion
{
    private static final Map<CloudProvider, Map<String, Country>> REGIONS = new EnumMap<>(CloudProvider.class);
    /** OVHcloud numbers its regions after their datacenter's code, e.g. {@code GRA7} or {@code SBG5}. */
    private static final Map<String, Country> OVHCLOUD_DATACENTERS = new HashMap<>();

    static {
        /* AWS */
        regions(CloudProvider.aws, Country.US, "us-east-1", "us-east-2", "us-west-1", "us-west-2", "us-gov-east-1", "us-gov-west-1");
        regions(CloudProvider.aws, Country.CANADA, "ca-central-1", "ca-west-1");
        regions(CloudProvider.aws, Country.MEXICO, "mx-central-1");
        regions(CloudProvider.aws, Country.BRAZIL, "sa-east-1");
        regions(CloudProvider.aws, Country.IRELAND, "eu-west-1");
        regions(CloudProvider.aws, Country.UK, "eu-west-2");
        regions(CloudProvider.aws, Country.FRANCE, "eu-west-3");
        regions(CloudProvider.aws, Country.GERMANY, "eu-central-1");
        regions(CloudProvider.aws, Country.SWITZERLAND, "eu-central-2");
        regions(CloudProvider.aws, Country.ITALY, "eu-south-1");
        regions(CloudProvider.aws, Country.SPAIN, "eu-south-2");
        regions(CloudProvider.aws, Country.SWEDEN, "eu-north-1");
        regions(CloudProvider.aws, Country.SOUTH_AFRICA, "af-south-1");
        regions(CloudProvider.aws, Country.ISRAEL, "il-central-1");
        regions(CloudProvider.aws, Country.BAHRAIN, "me-south-1");
        regions(CloudProvider.aws, Country.UAE, "me-central-1");
        regions(CloudProvider.aws, Country.HONG_KONG, "ap-east-1");
        regions(CloudProvider.aws, Country.TAIWAN, "ap-east-2");
        regions(CloudProvider.aws, Country.INDIA, "ap-south-1", "ap-south-2");
        regions(CloudProvider.aws, Country.SINGAPORE, "ap-southeast-1");
        regions(CloudProvider.aws, Country.AUSTRALIA, "ap-southeast-2", "ap-southeast-4");
        regions(CloudProvider.aws, Country.INDONESIA, "ap-southeast-3");
        regions(CloudProvider.aws, Country.MALAYSIA, "ap-southeast-5");
        regions(CloudProvider.aws, Country.NEW_ZEALAND, "ap-southeast-6");
        regions(CloudProvider.aws, Country.THAILAND, "ap-southeast-7");
        regions(CloudProvider.aws, Country.JAPAN, "ap-northeast-1", "ap-northeast-3");
        regions(CloudProvider.aws, Country.SOUTH_KOREA, "ap-northeast-2");

        /* Google Cloud */
        regions(CloudProvider.gcp, Country.US, "us-central1", "us-east1", "us-east4", "us-east5", "us-south1", "us-west1", "us-west2", "us-west3", "us-west4");
        regions(CloudProvider.gcp, Country.CANADA, "northamerica-northeast1", "northamerica-northeast2");
        regions(CloudProvider.gcp, Country.MEXICO, "northamerica-south1");
        regions(CloudProvider.gcp, Country.BRAZIL, "southamerica-east1");
        regions(CloudProvider.gcp, Country.CHILE, "southamerica-west1");
        regions(CloudProvider.gcp, Country.BELGIUM, "europe-west1");
        regions(CloudProvider.gcp, Country.UK, "europe-west2");
        regions(CloudProvider.gcp, Country.GERMANY, "europe-west3", "europe-west10");
        regions(CloudProvider.gcp, Country.NETHERLANDS, "europe-west4");
        regions(CloudProvider.gcp, Country.SWITZERLAND, "europe-west6");
        regions(CloudProvider.gcp, Country.ITALY, "europe-west8", "europe-west12");
        regions(CloudProvider.gcp, Country.FRANCE, "europe-west9");
        regions(CloudProvider.gcp, Country.FINLAND, "europe-north1");
        regions(CloudProvider.gcp, Country.SWEDEN, "europe-north2");
        regions(CloudProvider.gcp, Country.POLAND, "europe-central2");
        regions(CloudProvider.gcp, Country.SPAIN, "europe-southwest1");
        regions(CloudProvider.gcp, Country.SOUTH_AFRICA, "africa-south1");
        regions(CloudProvider.gcp, Country.ISRAEL, "me-west1");
        regions(CloudProvider.gcp, Country.QATAR, "me-central1");
        regions(CloudProvider.gcp, Country.SAUDI_ARABIA, "me-central2");
        regions(CloudProvider.gcp, Country.TAIWAN, "asia-east1");
        regions(CloudProvider.gcp, Country.HONG_KONG, "asia-east2");
        regions(CloudProvider.gcp, Country.JAPAN, "asia-northeast1", "asia-northeast2");
        regions(CloudProvider.gcp, Country.SOUTH_KOREA, "asia-northeast3");
        regions(CloudProvider.gcp, Country.INDIA, "asia-south1", "asia-south2");
        regions(CloudProvider.gcp, Country.SINGAPORE, "asia-southeast1");
        regions(CloudProvider.gcp, Country.INDONESIA, "asia-southeast2");
        regions(CloudProvider.gcp, Country.AUSTRALIA, "australia-southeast1", "australia-southeast2");

        /* Azure */
        regions(CloudProvider.azure, Country.US, "eastus", "eastus2", "centralus", "northcentralus", "southcentralus", "westcentralus", "westus", "westus2", "westus3");
        regions(CloudProvider.azure, Country.CANADA, "canadacentral", "canadaeast");
        regions(CloudProvider.azure, Country.MEXICO, "mexicocentral");
        regions(CloudProvider.azure, Country.BRAZIL, "brazilsouth", "brazilsoutheast");
        regions(CloudProvider.azure, Country.IRELAND, "northeurope");
        regions(CloudProvider.azure, Country.NETHERLANDS, "westeurope");
        regions(CloudProvider.azure, Country.UK, "uksouth", "ukwest");
        regions(CloudProvider.azure, Country.FRANCE, "francecentral", "francesouth");
        regions(CloudProvider.azure, Country.GERMANY, "germanywestcentral", "germanynorth");
        regions(CloudProvider.azure, Country.SWITZERLAND, "switzerlandnorth", "switzerlandwest");
        regions(CloudProvider.azure, Country.NORWAY, "norwayeast", "norwaywest");
        regions(CloudProvider.azure, Country.SWEDEN, "swedencentral", "swedensouth");
        regions(CloudProvider.azure, Country.POLAND, "polandcentral");
        regions(CloudProvider.azure, Country.ITALY, "italynorth");
        regions(CloudProvider.azure, Country.SPAIN, "spaincentral");
        regions(CloudProvider.azure, Country.AUSTRIA, "austriaeast");
        regions(CloudProvider.azure, Country.SOUTH_AFRICA, "southafricanorth", "southafricawest");
        regions(CloudProvider.azure, Country.ISRAEL, "israelcentral");
        regions(CloudProvider.azure, Country.QATAR, "qatarcentral");
        regions(CloudProvider.azure, Country.UAE, "uaenorth", "uaecentral");
        regions(CloudProvider.azure, Country.HONG_KONG, "eastasia");
        regions(CloudProvider.azure, Country.SINGAPORE, "southeastasia");
        regions(CloudProvider.azure, Country.JAPAN, "japaneast", "japanwest");
        regions(CloudProvider.azure, Country.SOUTH_KOREA, "koreacentral", "koreasouth");
        regions(CloudProvider.azure, Country.INDIA, "centralindia", "southindia", "westindia");
        regions(CloudProvider.azure, Country.INDONESIA, "indonesiacentral");
        regions(CloudProvider.azure, Country.MALAYSIA, "malaysiawest");
        regions(CloudProvider.azure, Country.AUSTRALIA, "australiaeast", "australiasoutheast", "australiacentral", "australiacentral2");
        regions(CloudProvider.azure, Country.NEW_ZEALAND, "newzealandnorth");

        /* Scaleway */
        regions(CloudProvider.scaleway, Country.FRANCE, "fr-par");
        regions(CloudProvider.scaleway, Country.NETHERLANDS, "nl-ams");
        regions(CloudProvider.scaleway, Country.POLAND, "pl-waw");

        /* OVHcloud */
        regions(CloudProvider.ovhcloud, Country.FRANCE, "eu-west-par", "eu-west-gra", "eu-west-sbg", "eu-west-rbx");
        regions(CloudProvider.ovhcloud, Country.ITALY, "eu-south-mil");
        regions(CloudProvider.ovhcloud, Country.US, "us-east-va", "us-east-va-1", "us-west-or", "us-west-or-1");
        regions(CloudProvider.ovhcloud, Country.CANADA, "ca-east-tor", "ca-east-bhs");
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
     * @param provider the provider of the node, null when unknown
     * @param region e.g. {@code eu-west-3}, {@code europe-west9}, {@code francecentral}, {@code fr-par} or {@code GRA7}
     * @return the country of the region, empty when unknown, or when the provider is unknown and the providers naming the
     *     region disagree on its country
     */
    public static Optional<Country> country(ServerProviderId provider, String region)
    {
        if (region == null || region.isBlank())
            return Optional.empty();

        String key = region.strip().toLowerCase(Locale.ROOT);
        Optional<CloudProvider> known = cloudProvider(provider);
        if (known.isPresent())
            return country(known.get(), key);

        Set<Country> candidates = Stream.of(CloudProvider.values())
            .map(candidate -> country(candidate, key))
            .flatMap(Optional::stream)
            .collect(Collectors.toSet());
        return candidates.size() == 1 ? candidates.stream().findFirst() : Optional.empty();
    }

    private static Optional<Country> country(CloudProvider provider, String key)
    {
        Country country = REGIONS.getOrDefault(provider, Map.of()).get(key);
        if (country != null || provider != CloudProvider.ovhcloud)
            return Optional.ofNullable(country);
        return Optional.ofNullable(OVHCLOUD_DATACENTERS.get(key.replaceFirst("\\d+$", "")));
    }

    private static Optional<CloudProvider> cloudProvider(ServerProviderId provider)
    {
        if (provider == null)
            return Optional.empty();
        return Stream.of(CloudProvider.values())
            .filter(candidate -> candidate.name().equalsIgnoreCase(provider.key()))
            .findFirst();
    }

    private static void regions(CloudProvider provider, Country country, String... names)
    {
        Map<String, Country> regions = REGIONS.computeIfAbsent(provider, ignored -> new HashMap<>());
        for (String name : names)
            regions.put(name, country);
    }

    private static void datacenters(Country country, String... codes)
    {
        for (String code : codes)
            OVHCLOUD_DATACENTERS.put(code, country);
    }
}
