package tech.illuin.wombat.module.kubernetes_static.activity;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.kubernetes.CPUUsage;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ClusterInfo;
import tech.illuin.wombat.module.kubernetes_static.KubernetesStaticProfile;
import tech.illuin.wombat.module.kubernetes_static.scenario.evaluator.CompositeScenarioEvaluator;
import tech.illuin.wombat.module.kubernetes_static.scenario.evaluator.ScenarioEvaluator;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.module.Settings;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class KubernetesStaticActivityResolver implements WombatActivityResolver
{
    private final ScenarioEvaluator evaluator;

    public KubernetesStaticActivityResolver()
    {
        this(new CompositeScenarioEvaluator());
    }

    public KubernetesStaticActivityResolver(ScenarioEvaluator evaluator)
    {
        this.evaluator = evaluator;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.profile() instanceof KubernetesStaticProfile;
    }

    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<AssetProfile> profile, Versioned<Settings> settings, TimeRange range, AssetFilter filter)
    {
        List<ActivityData> activities = new ArrayList<>();
        for (Versioned.Version<KubernetesStaticProfile> version : profile.as(KubernetesStaticProfile.class).over(range).toList())
            this.resolve(identity, version.value(), version.range(), filter).ifPresent(activity -> activities.addAll(activity.activity()));
        return activities.isEmpty() ? Optional.empty() : Optional.of(new AssetActivity(identity, activities));
    }

    /**
     * Resolves the activity over {@code range}, over which the asset declared {@code profile}.
     */
    private Optional<AssetActivity> resolve(AssetIdentity identity, KubernetesStaticProfile profile, TimeRange range, AssetFilter filter)
    {
        Set<String> serviceIds = filter == null ? Collections.emptySet() : filter.filterServiceIds(identity);

        String assetId = identity.id();
        boolean kept = serviceIds.isEmpty() || serviceIds.contains(assetId);
        Map<String, Double> containerShares = kept ? Map.of(assetId, 1.0) : Map.of();
        Map<String, ClusterInfo> containerLocations = kept ? Map.of(assetId, new ClusterInfo(assetId, "default")) : Map.of();

        ZoneId zone = profile.zoneId() != null ? profile.zoneId() : ZoneOffset.UTC;

        List<ActivityData> activities = new ArrayList<>();
        for (TimeRange slot : range.split())
        {
            Duration step = resolveSamplingStep(slot.resolution());
            List<TimeRange> subSlots = slot.split(step);

            double totalLoad = 0.0;
            for (TimeRange subSlot : subSlots)
            {
                Instant midpoint = subSlot.start().plus(subSlot.resolution().dividedBy(2));
                ZonedDateTime zonedDateTime = midpoint.atZone(zone);
                totalLoad += this.evaluator.evaluate(zonedDateTime, profile.scenarios());
            }

            double meanLoadFactor = subSlots.isEmpty() ? 0.0 : totalLoad / subSlots.size();

            activities.add(new KubernetesActivityData(
                ActivityRegime.MODELED,
                slot,
                CPUUsage.relative(meanLoadFactor),
                containerShares,
                containerLocations
            ));
        }

        return Optional.of(new AssetActivity(identity, activities));
    }

    private static Duration resolveSamplingStep(Duration slotDuration)
    {
        if (slotDuration.compareTo(Duration.ofHours(1)) >= 0)
            return Duration.ofHours(1);
        return slotDuration;
    }
}
