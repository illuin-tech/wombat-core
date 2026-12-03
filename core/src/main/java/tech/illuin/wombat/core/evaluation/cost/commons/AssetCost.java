package tech.illuin.wombat.core.evaluation.cost.commons;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;

import java.util.List;

/**
 * What an asset costs over a range, the counterpart of an {@code AssetImpact}.
 *
 * @param cost         the asset's cost, in each currency its services were priced in; {@link Money#NONE} when nothing was
 *                     priced
 * @param serviceCosts what each of its services costs; empty when none was computed
 * @param warnings     what the evaluation had to assume or leave out, e.g. a service it could not price; empty when
 *                     nothing
 */
public record AssetCost(
    AssetIdentity assetIdentity,
    Money cost,
    List<ServiceCost> serviceCosts,
    TimeRange range,
    List<String> warnings
) implements AssetEvaluation
{
    public AssetCost
    {
        cost = cost != null ? cost : Money.NONE;
        serviceCosts = serviceCosts != null ? serviceCosts : List.of();
        warnings = warnings != null ? List.copyOf(warnings) : List.of();
    }

    /**
     * The cost of an asset, with nothing to warn about.
     */
    public AssetCost(AssetIdentity assetIdentity, Money cost, List<ServiceCost> serviceCosts, TimeRange range)
    {
        this(assetIdentity, cost, serviceCosts, range, List.of());
    }

    @Override
    public EvaluationType type()
    {
        return EvaluationType.COST;
    }
}
