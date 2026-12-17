package tech.illuin.wombat.module.kubernetes_static.activity;

import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.Asset;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.module.kubernetes_static.KubernetesStaticModule;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.kubernetes.CPUUsage;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.activity.kubernetes.RelativeCPUUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;

import tech.illuin.wombat.module.kubernetes_static.KubernetesStaticProfile;
import tech.illuin.wombat.module.kubernetes_static.scenario.BatchActivityScenario;
import tech.illuin.wombat.module.kubernetes_static.scenario.ConstantScenario;
import tech.illuin.wombat.module.kubernetes_static.scenario.UserActivityScenario;
import tech.illuin.wombat.module.kubernetes_static.scenario.tools.ApplicabilityFilter;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

public class KubernetesStaticActivityResolverTest
{
    private final KubernetesStaticActivityResolver resolver = new KubernetesStaticActivityResolver();

    @Test
    void resolvesConstantLoadIntoRelativeUsage()
    {
        Asset asset = Asset.of(AssetIdentity.of("k8s-static-1", "env-test", KubernetesStaticModule.TYPE), KubernetesStaticModule.TYPE, new KubernetesStaticProfile(
                ServerProviderId.of("aws"),
                CloudInstanceId.of("m5.xlarge"),
                Country.FRANCE,
                Lifetime.ofYears(5),
                ZoneOffset.UTC,
                List.of(new ConstantScenario(0.25, null))
            ), Settings.NONE);

        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-11-01T02:00:00Z");
        TimeRange range = new TimeRange(start, end, Duration.ofHours(1));

        Optional<AssetActivity> result = this.resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);
        assertTrue(result.isPresent());

        AssetActivity activity = result.get();
        assertEquals(asset.identity(), activity.assetIdentity());
        assertEquals(2, activity.activity().size());

        for (var actData : activity.activity())
        {
            assertInstanceOf(KubernetesActivityData.class, actData);
            KubernetesActivityData k8sData = (KubernetesActivityData) actData;
            assertEquals(ActivityRegime.MODELED, k8sData.regime());
            assertEquals(CPUUsage.relative(0.25), k8sData.cpuUsage());
            assertEquals(1.0, k8sData.containerShares().get("k8s-static-1"));
        }
    }

    @Test
    void keepsItsContainerOnlyWhenTheFilterNamesTheAsset()
    {
        Asset asset = Asset.of(AssetIdentity.of("k8s-static-1", "env-test", KubernetesStaticModule.TYPE), KubernetesStaticModule.TYPE, new KubernetesStaticProfile(ServerProviderId.of("aws"), CloudInstanceId.of("m5.xlarge"), Country.FRANCE, Lifetime.ofYears(5), ZoneOffset.UTC, List.of(new ConstantScenario(0.25, null))), Settings.NONE);
        TimeRange range = new TimeRange(Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-01T01:00:00Z"), Duration.ofHours(1));

        KubernetesActivityData named = (KubernetesActivityData) this.resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter("k8s-static-1")).orElseThrow().activity().getFirst();
        KubernetesActivityData other = (KubernetesActivityData) this.resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, filter("api")).orElseThrow().activity().getFirst();

        assertEquals(Map.of("k8s-static-1", 1.0), named.containerShares());
        assertEquals(Map.of(), other.containerShares());
        assertEquals(Map.of(), other.containerLocations());
    }

    @Test
    void resolvesSuperposedScenariosAcrossTimeSlots()
    {
        // Combine baseline (0.10), diurnal (0.10 -> 0.75, 09:00 - 18:00), batch (0.0 -> 0.90, 02:00 - 04:00)
        Asset asset = Asset.of(AssetIdentity.of("k8s-static-2", "env-test", KubernetesStaticModule.TYPE), KubernetesStaticModule.TYPE, new KubernetesStaticProfile(
                ServerProviderId.of("aws"),
                CloudInstanceId.of("c5.2xlarge"),
                Country.GERMANY,
                Lifetime.ofYears(4),
                ZoneOffset.UTC,
                List.of(
                    new ConstantScenario(0.10, null),
                    new UserActivityScenario(0.10, 0.75, LocalTime.of(9, 0), LocalTime.of(18, 0), UserActivityScenario.CurveShape.SINUSOIDAL, 0.0, null),
                    new BatchActivityScenario(0.0, 0.90, LocalTime.of(2, 0), Duration.ofHours(2), 0.0, BatchActivityScenario.SmoothingMode.NONE, null)
                )
            ), Settings.NONE);

        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-11-02T00:00:00Z");
        TimeRange range = new TimeRange(start, end, Duration.ofHours(1));

        Optional<AssetActivity> result = this.resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);
        assertTrue(result.isPresent());

        List<KubernetesActivityData> slots = result.get().activity().stream()
            .map(a -> (KubernetesActivityData) a)
            .toList();

        assertEquals(24, slots.size());

        // Slot 2: 02:00-03:00 -> batch active (0.90 fraction)
        assertEquals(CPUUsage.relative(0.90), slots.get(2).cpuUsage());

        // Slot 13: 13:00-14:00 (midpoint 13:30) -> peak user activity (0.75 fraction)
        assertEquals(CPUUsage.relative(0.75), slots.get(13).cpuUsage());

        // Slot 22: 22:00-23:00 -> constant baseline (0.10 fraction)
        assertEquals(CPUUsage.relative(0.10), slots.get(22).cpuUsage());
    }

    @Test
    void resolvesActivityForMultiNodeClusterWithoutPreMultiplyingLoad()
    {
        Asset asset = Asset.of(AssetIdentity.of("k8s-static-3", "env-test", KubernetesStaticModule.TYPE), KubernetesStaticModule.TYPE, new KubernetesStaticProfile(
                ServerProviderId.of("aws"),
                CloudInstanceId.of("m5.2xlarge"),
                Country.FRANCE,
                Lifetime.ofYears(5),
                3,
                ZoneOffset.UTC,
                List.of(new ConstantScenario(0.50, null))
            ), Settings.NONE);

        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-11-01T01:00:00Z");
        TimeRange range = new TimeRange(start, end, Duration.ofHours(1));

        Optional<AssetActivity> result = this.resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);
        assertTrue(result.isPresent());

        AssetActivity activity = result.get();
        assertEquals(1, activity.activity().size());

        KubernetesActivityData k8sData = (KubernetesActivityData) activity.activity().getFirst();
        assertEquals(ActivityRegime.MODELED, k8sData.regime());
        // Emits single-node relative load 0.50
        assertEquals(CPUUsage.relative(0.50), k8sData.cpuUsage());
    }

    @Test
    void resolvesDailyResolutionWithHourlySampling()
    {
        Asset asset = Asset.of(AssetIdentity.of("k8s-static-daily", "env-test", KubernetesStaticModule.TYPE), KubernetesStaticModule.TYPE, new KubernetesStaticProfile(
                ServerProviderId.of("aws"),
                CloudInstanceId.of("c5.2xlarge"),
                Country.FRANCE,
                Lifetime.ofYears(4),
                ZoneOffset.UTC,
                List.of(
                    new ConstantScenario(0.10, null),
                    new UserActivityScenario(0.10, 0.90, LocalTime.of(9, 0), LocalTime.of(18, 0), UserActivityScenario.CurveShape.SINUSOIDAL, 0.0, null)
                )
            ), Settings.NONE);

        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-11-02T00:00:00Z");
        TimeRange range = new TimeRange(start, end, Duration.ofDays(1));

        Optional<AssetActivity> result = this.resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null);
        assertTrue(result.isPresent());

        AssetActivity activity = result.get();
        assertEquals(1, activity.activity().size());

        KubernetesActivityData slot = (KubernetesActivityData) activity.activity().getFirst();
        assertEquals(ActivityRegime.MODELED, slot.regime());
        assertEquals(range, slot.range());

        // 24 sub-slots evaluated at hourly resolution:
        // 15 constant slots (0.10) + 9 sinusoidal user slots (0.10 -> 0.90)
        // Mean load: (15 * 0.10 + 9 * 0.10 + 0.80 * (1 / sin(10 deg))) / 24 ≈ 0.291959
        assertInstanceOf(RelativeCPUUsage.class, slot.cpuUsage());
        assertEquals(0.291959, ((RelativeCPUUsage) slot.cpuUsage()).ratio(), 1e-4);
    }

    @Test
    void averagesTheSameLoadAtEveryResolution()
    {
        Asset asset = Asset.of(AssetIdentity.of("k8s-resolutions", "env-test", KubernetesStaticModule.TYPE), KubernetesStaticModule.TYPE, new KubernetesStaticProfile(
                ServerProviderId.of("aws"),
                CloudInstanceId.of("c5.2xlarge"),
                Country.FRANCE,
                Lifetime.ofYears(4),
                ZoneOffset.UTC,
                List.of(
                    new ConstantScenario(0.10, null),
                    new UserActivityScenario(0.10, 0.75, LocalTime.of(9, 0), LocalTime.of(18, 0), UserActivityScenario.CurveShape.BELL, 0.0, new ApplicabilityFilter(Set.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY), Set.of())),
                    new BatchActivityScenario(0.0, 0.90, LocalTime.of(2, 0), Duration.ofHours(2), 0.0, BatchActivityScenario.SmoothingMode.SMOOTH_STEP, null)
                )
            ), Settings.NONE);

        /* Four whole weeks, so that a weekly split discards nothing */
        Instant start = Instant.parse("2026-11-02T00:00:00Z");
        Instant end = Instant.parse("2026-11-30T00:00:00Z");

        Map<Duration, Double> loadHours = new LinkedHashMap<>();
        for (Duration resolution : List.of(Duration.ofHours(1), Duration.ofDays(1), Duration.ofDays(7)))
            loadHours.put(resolution, this.loadHours(asset, new TimeRange(start, end, resolution)));

        double hourly = loadHours.get(Duration.ofHours(1));
        assertAll(loadHours.entrySet().stream().map(total -> () -> assertEquals(
            hourly, total.getValue(), hourly * 1e-4, "load-hours at " + total.getKey()
        )));
    }

    /* The load integrated over the range, in node-hours at full load */
    private double loadHours(Asset asset, TimeRange range)
    {
        return this.resolver.resolve(asset.identity(), Versioned.of(asset.profile()), Versioned.of(asset.settings()), range, null).orElseThrow().activity().stream()
            .map(a -> (KubernetesActivityData) a)
            .mapToDouble(a -> ((RelativeCPUUsage) a.cpuUsage()).ratio() * a.range().resolution().toSeconds() / 3600.0)
            .sum();
    }

    private static AssetFilter filter(String serviceId)
    {
        return new AssetFilter(new AssetFilter.Environment("env-test", Set.of(new AssetFilter.Asset("k8s-static-1", Set.of(serviceId)))));
    }
}
