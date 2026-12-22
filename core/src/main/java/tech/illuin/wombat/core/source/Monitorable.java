package tech.illuin.wombat.core.source;

/**
 * Settings of an asset the {@link AssetMonitor} polls every {@link #period()}: only such an asset can leave its profile
 * to infer, which the monitor resolves on the same heartbeat.
 */
public interface Monitorable
{
    Period period();
}
