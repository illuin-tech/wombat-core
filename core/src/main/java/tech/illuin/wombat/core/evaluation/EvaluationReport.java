package tech.illuin.wombat.core.evaluation;

import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.asset.AssetIdentity;

import java.util.List;
import java.util.Optional;

/**
 * The evaluations of the assets, the assets that could not be evaluated, and the activity the evaluations were made
 * from.
 *
 * @param activities the activity resolved for each evaluated asset, one per asset
 */
public record EvaluationReport(
    List<AssetEvaluation> evaluations,
    List<AssetEvaluationFailure> failures,
    List<AssetActivity> activities
)
{
    public EvaluationReport
    {
        evaluations = evaluations != null ? List.copyOf(evaluations) : List.of();
        failures = failures != null ? List.copyOf(failures) : List.of();
        activities = activities != null ? List.copyOf(activities) : List.of();
    }

    /**
     * A report with no activity.
     */
    public EvaluationReport(List<AssetEvaluation> evaluations, List<AssetEvaluationFailure> failures)
    {
        this(evaluations, failures, List.of());
    }

    /**
     * @return the activity the evaluations of the asset identified by {@code identity} were made from, empty when it
     *         was not evaluated
     */
    public Optional<AssetActivity> activity(AssetIdentity identity)
    {
        return this.activities.stream()
            .filter(activity -> activity.assetIdentity().equals(identity))
            .findFirst();
    }

    public <E extends AssetEvaluation> List<E> evaluations(Class<E> evalType)
    {
        return this.evaluations.stream()
            .filter(evalType::isInstance)
            .map(evalType::cast)
            .toList();
    }
}
