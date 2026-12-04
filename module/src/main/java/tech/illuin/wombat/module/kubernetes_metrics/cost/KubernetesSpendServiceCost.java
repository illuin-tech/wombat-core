package tech.illuin.wombat.module.kubernetes_metrics.cost;

import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;

/**
 * What a Kubernetes container cost, as its source reports it.
 */
public record KubernetesSpendServiceCost(
    String serviceId,
    AssetType assetType,
    AssetProfile profile,
    Money cost
) implements ServiceCost {}
