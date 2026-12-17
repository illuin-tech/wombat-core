package tech.illuin.wombat.module.llm_metrics.activity;

import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.Versioned;

import java.util.*;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;

public class LLMActivityResolver implements WombatActivityResolver
{
    private final LLMMetricResolver metricResolver;
    private final AssetType type;

    /**
     * @param type the type of the asset this resolver is built for
     *                 whole family
     */
    public LLMActivityResolver(LLMMetricResolver metricResolver, AssetType type)
    {
        this.metricResolver = metricResolver;
        this.type = type;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.type().family() == ServiceFamily.LLM;
    }

    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<AssetProfile> profile, Versioned<Settings> settings, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        Set<String> filteredServiceIds = filter == null ? Set.of() : filter.filterServiceIds(identity);
        ActivityRegime regime = this.type.regime();

        List<TimeRange> slots = range.split();

        Map<Long, Map<String, LLMServiceActivity>> activitiesPerSlot = this.metricResolver.serviceActivitiesPerBucket(range, identity.id());
        List<ActivityData> activities = slots.stream()
            .map(slot -> resolveSlot(regime, slot, activitiesPerSlot.getOrDefault(toEpochMs(slot.start()), Map.of()), filteredServiceIds))
            .flatMap(Optional::stream)
            .toList();

        return activities.isEmpty()
            ? Optional.empty()
            : Optional.of(new AssetActivity(identity, activities));
    }

    private static Optional<ActivityData> resolveSlot(ActivityRegime regime, TimeRange range, Map<String, LLMServiceActivity> activities, Set<String> filteredServiceIds)
    {
        if (!filteredServiceIds.isEmpty())
        {
            Map<String, LLMServiceActivity> filtered = new LinkedHashMap<>();
            activities.forEach((key, activity) -> {
                if (filteredServiceIds.contains(key) || (activity.model() != null && filteredServiceIds.stream().anyMatch(id -> Term.reads(id, activity.model()))))
                    filtered.put(key, activity);
            });
            activities = filtered;
        }

        if (activities.isEmpty())
            return Optional.empty();

        return Optional.of(new LLMActivityData(
            regime,
            range,
            activities
        ));
    }
}
