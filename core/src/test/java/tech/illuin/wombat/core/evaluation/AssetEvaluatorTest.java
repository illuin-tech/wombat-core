package tech.illuin.wombat.core.evaluation;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.profile.RecordedProfilePeriod;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.ResolvedContext;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.evaluation.impact.commons.Footprint;
import tech.illuin.wombat.core.evaluation.impact.commons.ImpactProvider;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.term.TermResolver;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AssetEvaluatorTest
{
    private static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "test", ActivityRegime.MODELED, ServiceFamily.LLM);
    private static final WombatServices SERVICES = new WombatServices(
        SecretResolver.standard(),
        new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
        TermResolver.DIRECT,
        List.of()
    );
    private static final TimeRange RANGE = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1_000));

    /* Four hourly buckets, for the tests on profile periods */
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final TimeRange HOURS = new TimeRange(T0, T0.plus(Duration.ofHours(4)), Duration.ofHours(1));
    private static final AssetProfile SMALL = new TestProfile("small");
    private static final AssetProfile LARGE = new TestProfile("large");

    @Test
    void evaluate_resolvesAssetsAddedAfterItsCreation() throws WombatEvaluationException
    {
        List<Asset> assets = new CopyOnWriteArrayList<>();
        List<RecordingResolver> created = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = evaluator(assets, created))
        {
            evaluator.report(RANGE, AssetFilter.none());
            assets.add(new TestAsset("a1"));
            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(1, created.size());
        assertEquals(List.of("a1"), created.getFirst().resolved);
    }

    @Test
    void evaluate_closesTheResolversOfRemovedAssets() throws WombatEvaluationException
    {
        List<Asset> assets = new CopyOnWriteArrayList<>(List.of(new TestAsset("a1"), new TestAsset("a2")));
        List<RecordingResolver> created = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = evaluator(assets, created))
        {
            evaluator.report(RANGE, AssetFilter.none());
            assets.removeIf(asset -> asset.identity().id().equals("a1"));
            evaluator.report(RANGE, AssetFilter.none());

            RecordingResolver a1 = created.stream().filter(r -> r.resolved.contains("a1")).findFirst().orElseThrow();
            RecordingResolver a2 = created.stream().filter(r -> r.resolved.contains("a2")).findFirst().orElseThrow();
            assertEquals(1, a1.closed.get());
            assertEquals(0, a2.closed.get());
        }
    }

    @Test
    void refresh_rebuildsTheResolversOfAnAsset() throws WombatEvaluationException
    {
        TestAsset asset = new TestAsset("a1");
        List<RecordingResolver> created = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = evaluator(List.of(asset), created))
        {
            evaluator.report(RANGE, AssetFilter.none());
            evaluator.refresh(asset.identity());
            evaluator.report(RANGE, AssetFilter.none());

            assertEquals(2, created.size());
            assertEquals(1, created.getFirst().closed.get());
            assertEquals(0, created.getLast().closed.get());
        }
    }

    @Test
    void evaluate_runsOnTheConfiguredExecutor() throws WombatEvaluationException
    {
        List<String> threads = new CopyOnWriteArrayList<>();
        ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "evaluator-test"));

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1"))), SERVICES, executor))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (resolved, profile, range, filter) -> {
                threads.add(Thread.currentThread().getName());
                return Optional.empty();
            });
            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(List.of("evaluator-test"), threads);
    }

    @Test
    void report_evaluatesWithTheResolvedProfile() throws WombatEvaluationException
    {
        AssetProfile inferred = new TestProfile("inferred");
        List<AssetProfile> evaluated = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(evaluated));
            evaluator.registerCostResolver(TYPE, recordingProfiles(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> (resolved, declared) -> List.of(ProfilePeriod.of(declared.range(), inferred)));

            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(List.of(inferred, inferred), evaluated);
    }

    @Test
    void report_keepsTheDeclaredProfileWhenNoProfileResolverAcceptsIt() throws WombatEvaluationException
    {
        List<AssetProfile> evaluated = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, declared) -> new WombatProfileResolver() {
                @Override
                public boolean accept(Asset candidate)
                {
                    return false;
                }

                @Override
                public List<ProfilePeriod> resolve(AssetIdentity candidate, ProfilePeriod period)
                {
                    throw new AssertionError("A profile resolver rejecting an asset must not resolve it");
                }
            });

            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(List.of(SMALL), evaluated);
    }

    @Test
    void report_failsOnlyThisAssetWhenItsProfileResolverCannotBeBuilt() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(new ArrayList<>()));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> {
                throw new IllegalStateException("no kubeconfig");
            });

            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(List.of(), report.evaluations());
            assertEquals(1, report.failures().size());
            assertTrue(report.failures().getFirst().reason().contains("no kubeconfig"));
        }
    }

    @Test
    void report_handsTheEvaluationResolversEachResolvedProfile() throws WombatEvaluationException
    {
        WombatProfileResolver inference = (asset, declared) -> List.of(
            ProfilePeriod.of(TimeRange.between(Instant.MIN, T0.plus(Duration.ofHours(2))), SMALL),
            ProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), LARGE)
        );
        Map<Instant, AssetProfile> patched = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", new TestProfile("inferable")))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, activity) -> {
                patched.put(activity.range().start(), profile);
                return impact(asset);
            });
            evaluator.registerProfileResolver(TYPE, (services, asset) -> inference);

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(
            T0, SMALL,
            T0.plus(Duration.ofHours(1)), SMALL,
            T0.plus(Duration.ofHours(2)), LARGE,
            T0.plus(Duration.ofHours(3)), LARGE
        ), patched);
    }

    @Test
    void computeImpact_tellsWhereAnInferredProfileComesFrom() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, activity) -> impact(asset));

            AssetImpact impact = (AssetImpact) evaluator.computeImpact(new TestAsset("a1"), new TestInferredProfile(), new TestActivity(RANGE)).orElseThrow();

            assertEquals(TestOrigin.INFERRED_FOR_TEST, impact.profileOrigin());
            assertEquals(List.of("a slice"), impact.warnings());
        }
    }

    @Test
    void computeImpact_keepsTheWarningsOfTheImpact_afterThoseOfAnInferredProfile() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, activity) -> new AssetImpact(
                asset, Footprint.sum(List.of()), List.of(), ImpactProvider.BOAVIZTA, RANGE, ProfileOrigin.DECLARED, List.of("a service left out")
            ));

            AssetImpact impact = (AssetImpact) evaluator.computeImpact(new TestAsset("a1"), new TestInferredProfile(), new TestActivity(RANGE)).orElseThrow();

            assertEquals(List.of("a slice", "a service left out"), impact.warnings());
        }
    }

    @Test
    void computeImpact_tellsADeclaredProfileIsDeclared() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, activity) -> impact(asset));

            AssetImpact impact = (AssetImpact) evaluator.computeImpact(new TestAsset("a1"), SMALL, new TestActivity(RANGE)).orElseThrow();

            assertEquals(ProfileOrigin.DECLARED, impact.profileOrigin());
            assertEquals(List.of(), impact.warnings());
        }
    }

    @Test
    void computeImpactAndCost_evaluateWithTheProfileInferredFromTheDeclaredOneOverTheActivity() throws WombatEvaluationException
    {
        AssetProfile inferable = new TestProfile("inferable");
        Map<ProfilePeriod, Boolean> resolvedFor = new ConcurrentHashMap<>();
        WombatProfileResolver inference = (asset, declared) -> {
            resolvedFor.put(declared, true);
            return List.of(
                ProfilePeriod.of(TimeRange.between(Instant.MIN, T0.plus(Duration.ofHours(2))), SMALL),
                ProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), LARGE)
            );
        };
        List<AssetProfile> impacts = new CopyOnWriteArrayList<>();
        List<AssetProfile> costs = new CopyOnWriteArrayList<>();
        TestActivity third = new TestActivity(new TimeRange(T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(3)), Duration.ofHours(1)));

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, activity) -> {
                impacts.add(profile);
                return impact(asset);
            });
            evaluator.registerCostResolver(TYPE, (services, declared) -> (asset, profile, activity) -> {
                costs.add(profile);
                return impact(asset);
            });
            evaluator.registerProfileResolver(TYPE, (services, asset) -> inference);

            evaluator.computeImpact(new TestAsset("a1", inferable), inferable, third);
            evaluator.computeCost(new TestAsset("a1", inferable), inferable, third);
        }

        assertEquals(Map.of(ProfilePeriod.of(third.range(), inferable), true), resolvedFor);
        assertEquals(List.of(LARGE), impacts);
        assertEquals(List.of(LARGE), costs);
    }

    @Test
    void report_tellsTheAssetsThatFailedOnceEach() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1"), new TestAsset("a2"))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (resolved, profile, range, filter) ->
                Optional.of(new AssetActivity(resolved, List.of(mock(ActivityData.class), mock(ActivityData.class))))
            );
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, activity) -> impact(asset));
            evaluator.registerCostResolver(TYPE, (services, declared) -> (asset, profile, activity) -> impact(asset));
            evaluator.registerProfileResolver(TYPE, (services, declared) -> new WombatProfileResolver() {
                @Override
                public boolean accept(Asset candidate)
                {
                    return candidate.identity().id().equals("a2");
                }

                @Override
                public List<ProfilePeriod> resolve(AssetIdentity candidate, ProfilePeriod period) throws WombatEvaluationException
                {
                    throw new WombatEvaluationException("forbidden to list nodes");
                }
            });

            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(4, report.evaluations().size());
            assertEquals(List.of(new AssetEvaluationFailure(new TestAsset("a2").identity(), "forbidden to list nodes")), report.failures());
        }
    }

    /* What the evaluations were made from, for the host to serve next to them without resolving it again */
    @Test
    void report_keepsTheActivityOfEachEvaluatedAsset() throws WombatEvaluationException
    {
        TestAsset active = new TestAsset("a1");
        TestAsset idle = new TestAsset("a2");
        AssetActivity activity = new AssetActivity(active.identity(), List.of(mock(ActivityData.class)));
        AtomicInteger resolutions = new AtomicInteger();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(active, idle)), SERVICES)
            .registerActivityResolver(TYPE, (services, asset) -> (WombatActivityResolver) (resolved, profile, range, filter) -> {
                resolutions.incrementAndGet();
                return resolved.equals(active.identity()) ? Optional.of(activity) : Optional.empty();
            })
            .registerImpactResolver(TYPE, (services, asset) -> (WombatEvaluationResolver) (evaluated, profile, data) -> impact(evaluated)))
        {
            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(List.of(activity), report.activities());
            assertEquals(Optional.of(activity), report.activity(active.identity()));
            assertEquals(Optional.empty(), report.activity(idle.identity()));
            assertEquals(2, resolutions.get());
        }
    }

    @Test
    void report_resolvesTheActivityOfEachDeclaredPeriodWithItsProfile() throws WombatEvaluationException
    {
        /* The profile changed at 02:00, on a bucket boundary */
        VersionHistory history = (asset, range) -> List.of(
            version(TimeRange.between(Instant.MIN, T0.plus(Duration.ofHours(2))), SMALL),
            version(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), LARGE)
        );
        Map<AssetProfile, TimeRange> activityCalls = new ConcurrentHashMap<>();
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", LARGE))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly(activityCalls));
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));

            EvaluationReport report = evaluator.report(HOURS, AssetFilter.none());

            assertEquals(4, report.evaluations().size());
            assertEquals(4, report.activity(new TestAsset("a1").identity()).orElseThrow().activity().size());
        }

        assertEquals(Map.of(
            SMALL, new TimeRange(T0, T0.plus(Duration.ofHours(2)), Duration.ofHours(1)),
            LARGE, new TimeRange(T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(4)), Duration.ofHours(1))
        ), activityCalls);
        assertEquals(Map.of(
            T0, SMALL,
            T0.plus(Duration.ofHours(1)), SMALL,
            T0.plus(Duration.ofHours(2)), LARGE,
            T0.plus(Duration.ofHours(3)), LARGE
        ), evaluated);
    }

    @Test
    void report_givesABucketStraddlingAChangeTheProfileActiveAtItsMiddle() throws WombatEvaluationException
    {
        /* Changed at 01:20, before the middle of the 01:00 bucket, and at 02:40, after the middle of the 02:00 one */
        VersionHistory history = (asset, range) -> List.of(
            version(TimeRange.between(T0, T0.plus(Duration.ofMinutes(80))), SMALL),
            version(TimeRange.between(T0.plus(Duration.ofMinutes(80)), T0.plus(Duration.ofMinutes(160))), LARGE),
            version(TimeRange.between(T0.plus(Duration.ofMinutes(160)), Instant.MAX), SMALL)
        );
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(
            T0, SMALL,
            T0.plus(Duration.ofHours(1)), LARGE,
            T0.plus(Duration.ofHours(2)), LARGE,
            T0.plus(Duration.ofHours(3)), SMALL
        ), evaluated);
    }

    @Test
    void report_resolvesTheActivityOnceForConsecutivePeriodsWithEqualProfiles() throws WombatEvaluationException
    {
        /* e.g. the asset was renamed at 02:00, its profile left as is */
        VersionHistory history = (asset, range) -> List.of(
            version(TimeRange.between(T0, T0.plus(Duration.ofHours(2))), new TestProfile("small")),
            version(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), new TestProfile("small"))
        );
        Map<AssetProfile, TimeRange> activityCalls = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly(activityCalls));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(SMALL, HOURS), activityCalls);
    }

    @Test
    void report_evaluatesWithTheCurrentProfileWhenTheHistoryKnowsNothing() throws WombatEvaluationException
    {
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", LARGE))), SERVICES, (asset, range) -> List.of()))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Set.of(LARGE), Set.copyOf(evaluated.values()));
        assertEquals(4, evaluated.size());
    }

    @Test
    void report_evaluatesWithTheProfilesRecorded_readBackByTheResolver_ratherThanInferringThemNow() throws WombatEvaluationException
    {
        AssetProfile inferable = new TestInferableProfile();
        VersionHistory history = new VersionHistory()
        {
            @Override
            public List<AssetVersion> versions(Asset asset, TimeRange range)
            {
                return List.of();
            }

            @Override
            public List<RecordedProfilePeriod> inferred(Asset asset, AssetVersion version)
            {
                return List.of(
                    RecordedProfilePeriod.of(TimeRange.between(T0, T0.plus(Duration.ofHours(1))), new RecordedProfile("test.v1", "small")),
                    RecordedProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(1)), Instant.MAX), new RecordedProfile("test.v1", "large"))
                );
            }
        };
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", inferable))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> new RecordingProfileResolver(SMALL, true));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(
            T0, SMALL,
            T0.plus(Duration.ofHours(1)), LARGE,
            T0.plus(Duration.ofHours(2)), LARGE,
            T0.plus(Duration.ofHours(3)), LARGE
        ), evaluated);
    }

    @Test
    void report_infersTheProfileNow_whenOneRecordedCannotBeReadBack() throws WombatEvaluationException
    {
        VersionHistory history = new VersionHistory()
        {
            @Override
            public List<AssetVersion> versions(Asset asset, TimeRange range)
            {
                return List.of();
            }

            @Override
            public List<RecordedProfilePeriod> inferred(Asset asset, AssetVersion version)
            {
                return List.of(RecordedProfilePeriod.of(TimeRange.between(T0, Instant.MAX), new RecordedProfile("acme.removed.v1", "?")));
            }
        };
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", new TestInferableProfile()))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> new RecordingProfileResolver(LARGE, false));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Set.of(LARGE), Set.copyOf(evaluated.values()));
    }

    @Test
    void recordProfile_tellsWhatTheResolverInfersNow_asItRecordsIt() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerProfileResolver(TYPE, (services, asset) -> new RecordingProfileResolver(new TestInferredProfile(), false));

            assertEquals(Optional.of(new RecordedProfile("test.v1", "inferred")), evaluator.recordProfile(new TestAsset("a1", new TestInferableProfile())));
        }
    }

    @Test
    void recordProfile_tellsNothing_forADeclaredProfile_orAnAssetNoResolverAccepts() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            assertEquals(Optional.empty(), evaluator.recordProfile(new TestAsset("a1", SMALL)));

            evaluator.registerProfileResolver(TYPE, (services, asset) -> new RecordingProfileResolver(SMALL, false));
            assertEquals(Optional.empty(), evaluator.recordProfile(new TestAsset("a2", SMALL)));
        }
    }

    @Test
    void report_infersAPastVersionLeftToInfer_asTheProfileResolverInfersItNow() throws WombatEvaluationException
    {
        /* Left to infer until 02:00, declared since: the declared one is handed back as is */
        AssetProfile inferable = new TestInferableProfile();
        VersionHistory history = (asset, range) -> List.of(
            version(TimeRange.between(T0, T0.plus(Duration.ofHours(2))), inferable),
            version(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), SMALL)
        );
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> (resolved, declared) ->
                List.of(ProfilePeriod.of(declared.range(), declared.profile() instanceof InferableProfile ? LARGE : declared.profile()))
            );

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(
            T0, LARGE,
            T0.plus(Duration.ofHours(1)), LARGE,
            T0.plus(Duration.ofHours(2)), SMALL,
            T0.plus(Duration.ofHours(3)), SMALL
        ), evaluated);
    }

    @Test
    void report_evaluatesEachBucketWithTheProfileInferredThen() throws WombatEvaluationException
    {
        /* The cluster's nodes were replaced at 03:00 */
        WombatProfileResolver inference = (asset, declared) -> List.of(
            ProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(3)), Instant.MAX), LARGE),
            ProfilePeriod.of(TimeRange.between(Instant.MIN, T0.plus(Duration.ofHours(3))), SMALL)
        );
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();
        Map<AssetProfile, TimeRange> activityCalls = new ConcurrentHashMap<>();
        AssetProfile inferable = new TestProfile("inferable");

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", inferable))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly(activityCalls));
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> inference);

            evaluator.report(HOURS, AssetFilter.none());
        }

        /* The activity is resolved with the declared profile, the evaluations with the inferred ones */
        assertEquals(Map.of(inferable, HOURS), activityCalls);
        assertEquals(Map.of(
            T0, SMALL,
            T0.plus(Duration.ofHours(1)), SMALL,
            T0.plus(Duration.ofHours(2)), SMALL,
            T0.plus(Duration.ofHours(3)), LARGE
        ), evaluated);
    }

    @Test
    void report_failsTheBucketsWhoseProfileTheEvaluationResolverRejects() throws WombatEvaluationException
    {
        VersionHistory history = (asset, range) -> List.of(
            version(TimeRange.between(T0, T0.plus(Duration.ofHours(2))), SMALL),
            version(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), LARGE)
        );

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", LARGE))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> new WombatEvaluationResolver() {
                @Override
                public boolean acceptProfile(AssetProfile profile)
                {
                    return LARGE.equals(profile);
                }

                @Override
                public AssetEvaluation resolve(AssetIdentity asset, AssetProfile profile, ActivityData activity)
                {
                    return impact(asset);
                }
            });

            EvaluationReport report = evaluator.report(HOURS, AssetFilter.none());

            assertEquals(2, report.evaluations().size());
            assertEquals(2, report.failures().size());
            assertTrue(report.failures().stream().allMatch(failure -> failure.reason().contains("does not accept profile TestProfile")));
        }
    }

    @Test
    void report_failsAnAssetWhoseProfileHistoryCannotBeRead() throws WombatEvaluationException
    {
        VersionHistory history = (asset, range) -> {
            throw new IllegalStateException("database unavailable");
        };

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly());

            EvaluationReport report = evaluator.report(HOURS, AssetFilter.none());

            assertEquals(List.of(), report.activities());
            assertEquals(1, report.failures().size());
            assertTrue(report.failures().getFirst().reason().contains("database unavailable"));
        }
    }

    @Test
    void report_resolvesEachVersionWithItsConfiguration_readThroughTheServices() throws WombatEvaluationException
    {
        /* The scope the asset is queried over changed at 02:00, its profile left as is */
        TestConfiguration before = new TestConfiguration("projects/before");
        TestConfiguration after = new TestConfiguration("projects/after");
        VersionHistory history = (asset, range) -> List.of(
            AssetVersion.of(TimeRange.between(T0, T0.plus(Duration.ofHours(2))), SMALL, before),
            AssetVersion.of(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), SMALL, after)
        );
        Map<TimeRange, TestConfiguration> resolvedWith = new ConcurrentHashMap<>();
        List<AssetType> types = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL, after))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, range, filter) -> {
                resolvedWith.put(range, services.versions().configuration(identity, range, TestConfiguration.class));
                types.add(services.versions().type(identity));
                return Optional.empty();
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(
            new TimeRange(T0, T0.plus(Duration.ofHours(2)), Duration.ofHours(1)), before,
            new TimeRange(T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(4)), Duration.ofHours(1)), after
        ), resolvedWith);
        assertEquals(List.of(TYPE, TYPE), types);
    }

    @Test
    void report_tellsTheVersionOfAnyPartOfTheRangeAResolverIsHanded_butNotOfARangeSpanningTwo() throws WombatEvaluationException
    {
        VersionHistory history = (asset, range) -> List.of(
            AssetVersion.of(TimeRange.between(T0, T0.plus(Duration.ofHours(2))), SMALL, new TestConfiguration("before")),
            AssetVersion.of(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), SMALL, new TestConfiguration("after"))
        );
        List<String> bucketScopes = new CopyOnWriteArrayList<>();
        List<String> spanning = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(new TestAsset("a1", SMALL))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, range, filter) -> {
                TimeRange firstBucket = range.split().getFirst();
                bucketScopes.add(services.versions().configuration(identity, firstBucket, TestConfiguration.class).scope());
                spanning.add(assertThrows(IllegalStateException.class, () -> services.versions().at(identity, HOURS)).getMessage());
                return Optional.empty();
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Set.of("before", "after"), Set.copyOf(bucketScopes));
        assertEquals(2, spanning.size());
        assertTrue(spanning.getFirst().contains("several versions"), spanning.getFirst());
    }

    @Test
    void computeActivity_tellsTheResolversTheConfigurationOfTheAssetItIsHanded() throws WombatActivityException
    {
        /* e.g. a simulated copy, which is not in the context */
        TestAsset simulated = new TestAsset("copy", SMALL, new TestConfiguration("projects/simulated"));
        List<TestConfiguration> resolvedWith = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, range, filter) -> {
                resolvedWith.add(services.versions().configuration(identity, range, TestConfiguration.class));
                return Optional.empty();
            });

            evaluator.computeActivity(simulated, SMALL, HOURS, null);
        }

        assertEquals(List.of(new TestConfiguration("projects/simulated")), resolvedWith);
    }

    @Test
    void services_tellNothingOutsideOfAnEvaluator()
    {
        AssetIdentity identity = new TestAsset("a1").identity();

        assertThrows(IllegalStateException.class, () -> SERVICES.versions().type(identity));
        assertThrows(IllegalStateException.class, () -> SERVICES.versions().at(identity, HOURS));
    }

    private static AssetImpact impact(AssetIdentity identity)
    {
        return new AssetImpact(identity, Footprint.sum(List.of()), List.of(), ImpactProvider.BOAVIZTA, RANGE);
    }

    private static AssetVersion version(TimeRange range, AssetProfile profile)
    {
        return AssetVersion.of(range, profile, AssetConfiguration.NONE);
    }

    private static ProcessorFactory<WombatActivityResolver> hourly()
    {
        return hourly(new ConcurrentHashMap<>());
    }

    /**
     * Resolves one activity per bucket, and tells the range it was asked for with each profile.
     */
    private static ProcessorFactory<WombatActivityResolver> hourly(Map<AssetProfile, TimeRange> calls)
    {
        return (services, declared) -> (asset, profile, range, filter) -> {
            calls.put(profile, range);
            List<ActivityData> activity = range.split().stream()
                .map(bucket -> (ActivityData) new TestActivity(bucket))
                .toList();
            return Optional.of(new AssetActivity(asset, activity));
        };
    }

    private static ProcessorFactory<WombatEvaluationResolver> recordingProfiles(List<AssetProfile> evaluated)
    {
        return (services, declared) -> (asset, profile, activity) -> {
            evaluated.add(profile);
            return mock(AssetEvaluation.class);
        };
    }

    private static ProcessorFactory<WombatEvaluationResolver> recordingBuckets(Map<Instant, AssetProfile> evaluated)
    {
        return (services, declared) -> (asset, profile, activity) -> {
            evaluated.put(activity.range().start(), profile);
            return impact(asset);
        };
    }

    private static AssetEvaluator evaluator(List<Asset> assets, List<RecordingResolver> created)
    {
        return new AssetEvaluator(contextOf(assets), SERVICES).registerActivityResolver(TYPE, (services, asset) -> {
            RecordingResolver resolver = new RecordingResolver();
            created.add(resolver);
            return resolver;
        });
    }

    private static WombatContextProvider contextOf(List<Asset> assets)
    {
        return () -> new ResolvedContext(new Environment("env", List.copyOf(assets)));
    }

    /**
     * Infers {@code inferred} as the cluster is now, unless {@code recordedOnly}, and records its profiles in a format of
     * its own: a module's profile-resolver overriding the neutral form.
     */
    private record RecordingProfileResolver(AssetProfile inferred, boolean recordedOnly) implements WombatProfileResolver
    {
        @Override
        public List<ProfilePeriod> resolve(AssetIdentity identity, ProfilePeriod declared)
        {
            if (this.recordedOnly)
                throw new AssertionError("A profile recorded is read back rather than inferred now");
            return List.of(ProfilePeriod.of(declared.range(), this.inferred));
        }

        @Override
        public Optional<RecordedProfile> record(AssetProfile profile)
        {
            return Optional.of(new RecordedProfile("test.v1", profile instanceof TestInferredProfile ? "inferred" : "other"));
        }

        @Override
        public Optional<AssetProfile> restore(RecordedProfile recorded)
        {
            if (!recorded.format().equals("test.v1"))
                return Optional.empty();
            return Optional.of(recorded.payload().equals("small") ? SMALL : LARGE);
        }
    }

    /** Resolves no activity: only which assets it was handed, and whether it was closed, matter here. */
    private static final class RecordingResolver implements WombatActivityResolver, AutoCloseable
    {
        private final List<String> resolved = Collections.synchronizedList(new ArrayList<>());
        private final AtomicInteger closed = new AtomicInteger();

        @Override
        public Optional<AssetActivity> resolve(AssetIdentity asset, AssetProfile profile, TimeRange range, AssetFilter filter)
        {
            this.resolved.add(asset.id());
            return Optional.empty();
        }

        @Override
        public void close()
        {
            this.closed.incrementAndGet();
        }
    }

    /** The origins a module would define for the profiles it infers. */
    private enum TestOrigin implements ProfileOrigin
    {
        INFERRED_FOR_TEST;

        @Override
        public String label()
        {
            return "Inferred for the test";
        }

        @Override
        public String description()
        {
            return "The profile is inferred for the test";
        }
    }

    private record TestProfile(String name) implements AssetProfile {}

    private record TestConfiguration(String scope) implements AssetConfiguration {}

    private record TestInferableProfile() implements InferableProfile {}

    private record TestInferredProfile() implements AssetProfile, InferredProfile
    {
        @Override
        public ProfileOrigin origin()
        {
            return TestOrigin.INFERRED_FOR_TEST;
        }

        @Override
        public List<String> warnings()
        {
            return List.of("a slice");
        }
    }

    private record TestActivity(TimeRange range) implements ActivityData
    {
        @Override
        public ServiceFamily family()
        {
            return ServiceFamily.LLM;
        }

        @Override
        public ActivityRegime regime()
        {
            return ActivityRegime.MODELED;
        }
    }

    private record TestAsset(String assetId, AssetProfile profile, AssetConfiguration configuration) implements Asset
    {
        TestAsset(String assetId)
        {
            this(assetId, null);
        }

        TestAsset(String assetId, AssetProfile profile)
        {
            this(assetId, profile, AssetConfiguration.NONE);
        }

        @Override
        public AssetIdentity identity()
        {
            return AssetIdentity.of(this.assetId, "env", this.type());
        }

        @Override
        public AssetType type()
        {
            return TYPE;
        }
    }
}
