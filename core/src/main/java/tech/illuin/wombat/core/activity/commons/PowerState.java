package tech.illuin.wombat.core.activity.commons;

/**
 * The share of a component's power a reading holds: what the service's activity draws, what the component draws
 * while idle, or both when the source cannot tell them apart.
 */
public enum PowerState
{
    ACTIVE_ONLY,
    IDLE_ONLY,
    ALL,
}
