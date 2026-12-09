package tech.illuin.wombat.core.activity.commons;

import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.ServiceFamily;

public interface ActivityData extends Timeboxed
{
    ServiceFamily family();

    ActivityRegime regime();
}
