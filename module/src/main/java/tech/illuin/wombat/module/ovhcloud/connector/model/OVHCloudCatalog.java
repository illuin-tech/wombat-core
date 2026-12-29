package tech.illuin.wombat.module.ovhcloud.connector.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * OVHcloud's Public Cloud catalog, with only the fields the module reads.
 *
 * @param addons everything it sells, instances included, one per billing mode and kind of region
 */
public record OVHCloudCatalog(
    List<Addon> addons
) {
    public OVHCloudCatalog
    {
        addons = addons == null ? List.of() : addons;
    }

    /**
     * @param product what it is a plan of, e.g. {@code publiccloud-instance}
     */
    public record Addon(
        String product,
        Blobs blobs
    ) {
        public Addon
        {
            blobs = blobs == null ? new Blobs(null) : blobs;
        }
    }

    public record Blobs(
        Technical technical
    ) {
        public Blobs
        {
            technical = technical == null ? new Technical(null, null, null, null, null) : technical;
        }
    }

    /**
     * What an instance is made of; the catalog leaves it out of a few instances.
     *
     * @param name the instance type, e.g. {@code b3-16}
     */
    public record Technical(
        String name,
        OS os,
        CPU cpu,
        Memory memory,
        GPU gpu
    ) {
        public Technical
        {
            os = os == null ? new OS(null) : os;
            cpu = cpu == null ? new CPU(null) : cpu;
            memory = memory == null ? new Memory(null) : memory;
            gpu = gpu == null ? new GPU(null) : gpu;
        }
    }

    /**
     * @param family {@code linux} or {@code windows}
     */
    public record OS(String family) {}

    public record CPU(BigDecimal cores) {}

    /**
     * @param size in GB
     */
    public record Memory(BigDecimal size) {}

    public record GPU(BigDecimal number) {}
}
