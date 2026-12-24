package tech.illuin.wombat.module.scaleway.referential;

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
import tech.illuin.wombat.module.scaleway.ScalewayModule;
import tech.illuin.wombat.module.scaleway.connector.ScalewayClient;
import tech.illuin.wombat.module.scaleway.connector.model.ScalewayProductPage;
import tech.illuin.wombat.module.scaleway.connector.model.ScalewayProductPage.Hardware;
import tech.illuin.wombat.module.scaleway.connector.model.ScalewayProductPage.Product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Stream;

import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.term;

/**
 * Scaleway, followed by the instance types of its product catalog, e.g. {@code scaleway:PRO2-L}, with their
 * specifications.
 * <p>
 * The catalog sells an instance type once per availability zone, with the same specifications in each. It still names
 * those it has retired, without specifications: they are listed too, for the servers and vocabularies that name them.
 */
public class ScalewayReferential implements Referential
{
    private final ScalewayClient client;

    private static final ServerProviderId PROVIDER = ServerProviderId.of(ScalewayModule.VOCABULARY, "scaleway");
    private static final BigDecimal BYTES_PER_GIB = BigDecimal.valueOf(1L << 30);

    private static final Logger logger = LoggerFactory.getLogger(ScalewayReferential.class);

    public ScalewayReferential(ScalewayClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return ScalewayModule.VOCABULARY;
    }

    /**
     * @return Scaleway, then its instance types, sorted; none when a page of the catalog cannot be fetched
     */
    @Override
    public List<TermEntry> entries()
    {
        List<Product> products;
        try {
            products = this.products();
        }
        catch (FeignException e) {
            logger.warn("Could not fetch the Scaleway catalog: {}", e.getMessage());
            return List.of();
        }

        SortedMap<String, Hardware> instanceTypes = new TreeMap<>();
        products.stream()
            .map(Product::properties)
            .filter(properties -> properties.instance().offerId() != null && !properties.instance().offerId().isBlank())
            .forEach(properties -> instanceTypes.putIfAbsent(properties.instance().offerId(), properties.hardware()));

        /* Not even the provider: an empty listing is how the host knows to keep what was listed before */
        if (instanceTypes.isEmpty())
            return List.of();
        return Stream.concat(
            Stream.of(new TermEntry(PROVIDER, "Scaleway", Map.of())),
            instanceTypes.entrySet().stream().map(instanceType -> entry(instanceType.getKey(), instanceType.getValue()))
        ).toList();
    }

    private List<Product> products()
    {
        List<Product> products = new ArrayList<>();
        for (int page = 1; ; page++)
        {
            ScalewayProductPage response = this.client.instances(page);
            products.addAll(response.products());
            if (response.products().isEmpty() || page * ScalewayClient.PAGE_SIZE >= response.totalCount())
                return products;
        }
    }

    private static TermEntry entry(String instanceType, Hardware hardware)
    {
        BigDecimal ram = hardware.ram().size();

        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        metadata.put(CloudInstances.PROVIDER_ID.key(), term(PROVIDER));
        put(metadata, CloudInstances.VCPUS, hardware.cpu().virtual().count(), null);
        put(metadata, CloudInstances.MEMORY, ram == null ? null : ram.divide(BYTES_PER_GIB), "GiB");
        put(metadata, CloudInstances.GPUS, hardware.gpu().count(), null);
        return new TermEntry(CloudInstanceId.of(ScalewayModule.VOCABULARY, instanceType), null, metadata);
    }

    private static void put(Map<String, MetadataValue> metadata, CloudInstances key, BigDecimal value, String unit)
    {
        if (value != null)
            metadata.put(key.key(), numeric(value, unit));
    }
}
