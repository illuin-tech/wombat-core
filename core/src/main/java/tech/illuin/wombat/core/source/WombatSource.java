package tech.illuin.wombat.core.source;

import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.module.AssetProcessor;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.source.data.MetricData;

import java.time.Instant;
import java.util.List;

public interface WombatSource extends AssetProcessor
{
    List<MetricData> source(
        AssetIdentity identity,
        Profile profile,
        Settings settings,
        Instant heartbeat,
        Instant lastActivation
    ) throws WombatSourceException;
}
