package tech.illuin.wombat.module.ovhcloud.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.core.term.glossary.Glossary.CloudInstances;
import tech.illuin.wombat.module.ovhcloud.OVHCloudModule;
import tech.illuin.wombat.module.ovhcloud.connector.OVHCloudClient;
import tech.illuin.wombat.module.ovhcloud.connector.model.OVHCloudCatalog;
import tech.illuin.wombat.module.ovhcloud.connector.model.OVHCloudCatalog.Technical;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Stream;

import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.term;

/**
 * OVHcloud, followed by the instance types of its Public Cloud catalog, e.g. {@code ovhcloud:b3-16}, with their
 * specifications.
 * <p>
 * The catalog sells an instance type under several plans, by billing mode and kind of region, all with the same
 * specifications. Its Windows instance types, e.g. {@code win-b2-60}, are left out: they are the Linux ones with a
 * license.
 */
public class OVHCloudReferential implements Referential
{
    private final OVHCloudClient client;

    private static final ServerProviderId PROVIDER = ServerProviderId.of(OVHCloudModule.VOCABULARY, "ovhcloud");
    private static final String INSTANCE_PRODUCT = "publiccloud-instance";
    private static final String LINUX = "linux";

    private static final Logger logger = LoggerFactory.getLogger(OVHCloudReferential.class);

    public OVHCloudReferential(OVHCloudClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return OVHCloudModule.VOCABULARY;
    }

    /**
     * @return OVHcloud, then its instance types, sorted; none when the catalog cannot be fetched
     */
    @Override
    public List<TermEntry> entries()
    {
        OVHCloudCatalog catalog;
        try {
            catalog = this.client.catalog();
        }
        catch (FeignException e) {
            logger.warn("Could not fetch the OVHcloud catalog: {}", e.getMessage());
            return List.of();
        }

        SortedMap<String, Technical> instanceTypes = new TreeMap<>();
        catalog.addons().stream()
            .filter(addon -> INSTANCE_PRODUCT.equals(addon.product()))
            .map(addon -> addon.blobs().technical())
            .filter(technical -> LINUX.equals(technical.os().family()))
            .filter(technical -> technical.name() != null && !technical.name().isBlank())
            .forEach(technical -> instanceTypes.putIfAbsent(technical.name(), technical));

        /* Not even the provider: an empty listing is how the host knows to keep what was listed before */
        if (instanceTypes.isEmpty())
            return List.of();
        return Stream.concat(
            Stream.of(new TermEntry(PROVIDER, "OVHcloud", Map.of())),
            instanceTypes.values().stream().map(OVHCloudReferential::entry)
        ).toList();
    }

    private static TermEntry entry(Technical technical)
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        metadata.put(CloudInstances.PROVIDER_ID.key(), term(PROVIDER));
        put(metadata, CloudInstances.VCPUS, technical.cpu().cores(), null);
        put(metadata, CloudInstances.MEMORY, technical.memory().size(), "GB");
        put(metadata, CloudInstances.GPUS, technical.gpu().number(), null);
        return new TermEntry(CloudInstanceId.of(OVHCloudModule.VOCABULARY, technical.name()), null, metadata);
    }

    private static void put(Map<String, MetadataValue> metadata, CloudInstances key, BigDecimal value, String unit)
    {
        if (value != null)
            metadata.put(key.key(), numeric(value, unit));
    }
}
