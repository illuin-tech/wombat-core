package tech.illuin.wombat.module.scaleway.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

/**
 * A page of Scaleway's public product catalog, with only the fields the module reads.
 *
 * @param products   an instance type is one product per availability zone
 * @param totalCount how many products all the pages hold
 */
public record ScalewayProductPage(
    List<Product> products,
    @JsonProperty("total_count") int totalCount
) {
    public ScalewayProductPage
    {
        products = products == null ? List.of() : products;
    }

    public record Product(
        Properties properties
    ) {
        public Product
        {
            properties = properties == null ? new Properties(null, null) : properties;
        }
    }

    /**
     * @param hardware what the instance is made of; the catalog leaves it out of those it has retired
     */
    public record Properties(
        Instance instance,
        Hardware hardware
    ) {
        public Properties
        {
            instance = instance == null ? new Instance(null) : instance;
            hardware = hardware == null ? new Hardware(null, null, null) : hardware;
        }
    }

    /**
     * @param offerId the instance type, e.g. {@code PRO2-L}
     */
    public record Instance(@JsonProperty("offer_id") String offerId) {}

    /**
     * @param gpu null when the instance has none
     */
    public record Hardware(
        CPU cpu,
        RAM ram,
        GPU gpu
    ) {
        public Hardware
        {
            cpu = cpu == null ? new CPU(null) : cpu;
            ram = ram == null ? new RAM(null) : ram;
            gpu = gpu == null ? new GPU(null) : gpu;
        }
    }

    public record CPU(Virtual virtual)
    {
        public CPU
        {
            virtual = virtual == null ? new Virtual(null) : virtual;
        }
    }

    /**
     * @param count the number of virtual CPUs
     */
    public record Virtual(BigDecimal count) {}

    /**
     * @param size in bytes
     */
    public record RAM(BigDecimal size) {}

    public record GPU(BigDecimal count) {}
}
