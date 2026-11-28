package tech.illuin.wombat.core.activity.commons;

/**
 * The hardware a power reading covers.
 */
public enum PowerComponent
{
    CPU,
    MEMORY,
    GPU,
    /** The whole machine, e.g. RAPL's psys zone or a BMC reading: it contains every other component. */
    PLATFORM,
}
