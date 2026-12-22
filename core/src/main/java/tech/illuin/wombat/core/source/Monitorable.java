package tech.illuin.wombat.core.source;

//FIXME: InferableProfile should be tied to Monitorable settings -> we only want to allow monitorables as potnential inferables
//FIXME: we want to use the AssetMonitor heartbeat as a the source of truth for triggering inferable resolving
public interface Monitorable
{
    Period period();
}
