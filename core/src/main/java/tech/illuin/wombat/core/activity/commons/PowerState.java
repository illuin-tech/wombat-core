package tech.illuin.wombat.core.activity.commons;

/**
 * The share of a component's power a reading holds, split by time: the component's power while it runs the service,
 * its power while it is idle, or both when the source cannot tell them apart.
 * <p>
 * Active and idle power add up to the component's whole power. Both hold the component's baseline draw, over the time
 * it runs the service and the time it is idle respectively: active power is not only what the activity adds to it.
 */
public enum PowerState
{
    ACTIVE_ONLY,
    IDLE_ONLY,
    ALL,
}
