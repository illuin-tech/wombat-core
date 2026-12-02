package tech.illuin.wombat.core.evaluation.impact.llm;

import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.profile.LLMProfile;
import tech.illuin.wombat.core.asset.profile.LLMProvider;
import tech.illuin.wombat.core.evaluation.impact.commons.Footprint;
import tech.illuin.wombat.core.evaluation.impact.commons.ServiceImpact;

public record LLMImpact(
    String serviceId,
    AssetType assetType,
    LLMProfile profile,
    LLMProvider provider,
    String model,
    Country location,
    Footprint footprint,
    TokenUsage tokens,
    double requestCount
) implements ServiceImpact {}
