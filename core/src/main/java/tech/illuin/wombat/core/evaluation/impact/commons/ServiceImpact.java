package tech.illuin.wombat.core.evaluation.impact.commons;

import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.type.AssetType;

public interface ServiceImpact
{
    String serviceId();

    Footprint footprint();

    Profile profile();

    AssetType assetType();
}
