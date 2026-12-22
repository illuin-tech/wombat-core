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
import tech.illuin.wombat.core.asset.SparseVersioned;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.*;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.context.InMemoryVersionHistory;
import tech.illuin.wombat.core.context.ResolvedContext;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.evaluation.impact.commons.Footprint;
import tech.illuin.wombat.core.evaluation.impact.commons.ImpactProvider;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.Settings;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
        Map.of(),
        null
    );
    private static final TimeRange RANGE = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1_000));

    /* Four hourly buckets, for the tests on versions */
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final TimeRange HOURS = new TimeRange(T0, T0.plus(Duration.ofHours(4)), Duration.ofHours(1));
    private static final Profile SMALL = new TestProfile("small");
    private static final Profile LARGE = new TestProfile("large");
    private static final Settings AFTER = new TestSettings("after");

    @Test
    void evaluate_resolvesAssetsAddedAfterItsCreation() throws WombatEvaluationException
    {
        List<Asset> assets = new CopyOnWriteArrayList<>();
        List<RecordingResolver> created = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = evaluator(assets, created))
        {
            evaluator.report(RANGE, AssetFilter.none());
            assets.add(testAsset("a1"));
            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(1, created.size());
        assertEquals(List.of("a1"), created.getFirst().resolved);
    }

    @Test
    void evaluate_closesTheResolversOfRemovedAssets() throws WombatEvaluationException
    {
        List<Asset> assets = new CopyOnWriteArrayList<>(List.of(testAsset("a1"), testAsset("a2")));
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
        Asset asset = testAsset("a1");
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

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1"))), SERVICES, executor))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (resolved, profile, settings, range, filter) -> {
                threads.add(Thread.currentThread().getName());
                return Optional.empty();
            });
            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(List.of("evaluator-test"), threads);
    }

    @Test
    void report_evaluatesWithTheProfileTheHistoryResolved_andTellsWhereItComesFrom() throws WombatEvaluationException
    {
        Profile inferable = new TestInferable("inferable");
        InMemoryVersionHistory history = new InMemoryVersionHistory();
        history.submit(testAsset("a1", inferable), new ResolvedProfile(LARGE, TestOrigin.INFERRED_FOR_TEST, List.of("a slice")), T0);
        List<Profile> evaluated = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", inferable))), services(history)))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> {
                evaluated.add(profile);
                return impact(asset);
            });

            AssetImpact impact = (AssetImpact) evaluator.report(RANGE, AssetFilter.none()).evaluations().getFirst();

            assertEquals(List.of(LARGE), evaluated);
            assertEquals(TestOrigin.INFERRED_FOR_TEST, impact.profileOrigin());
            assertEquals(List.of("a slice"), impact.warnings());
        }
    }

    @Test
    void report_keepsTheWarningsOfTheImpact_afterThoseOfTheResolvedProfile() throws WombatEvaluationException
    {
        Profile inferable = new TestInferable("inferable");
        InMemoryVersionHistory history = new InMemoryVersionHistory();
        history.submit(testAsset("a1", inferable), new ResolvedProfile(LARGE, TestOrigin.INFERRED_FOR_TEST, List.of("a slice")), T0);

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", inferable))), services(history)))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> new AssetImpact(
                asset, Footprint.sum(List.of()), List.of(), ImpactProvider.BOAVIZTA, RANGE, ProfileOrigin.DECLARED, List.of("a service left out")
            ));

            AssetImpact impact = (AssetImpact) evaluator.report(RANGE, AssetFilter.none()).evaluations().getFirst();

            assertEquals(List.of("a slice", "a service left out"), impact.warnings());
        }
    }

    @Test
    void report_evaluatesWithTheDeclaredProfile_whenNothingWasResolved() throws WombatEvaluationException
    {
        List<Profile> evaluated = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(evaluated));

            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(List.of(SMALL), evaluated);
    }

    @Test
    void report_failsTheBucketsOfAProfileLeftToInfer_whenNothingWasResolved() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", new TestInferable("inferable")))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(new ArrayList<>()));

            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(List.of(), report.evaluations());
            assertEquals(1, report.failures().size());
            assertTrue(report.failures().getFirst().reason().contains("its profile is not inferred"));
        }
    }

    @Test
    void computeImpact_tellsADeclaredProfileIsDeclared() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> impact(asset));

            AssetImpact impact = (AssetImpact) evaluator.computeImpact(testAsset("a1", SMALL), new TestActivity(RANGE)).orElseThrow();

            assertEquals(ProfileOrigin.DECLARED, impact.profileOrigin());
            assertEquals(List.of(), impact.warnings());
        }
    }

    @Test
    void computeImpactAndCost_evaluateWithTheProfileAndTheSettingsOfTheAssetTheyAreHanded() throws WombatEvaluationException
    {
        List<Profile> profiles = new CopyOnWriteArrayList<>();
        List<Settings> settingsSeen = new CopyOnWriteArrayList<>();
        ProcessorFactory<WombatEvaluationResolver> recording = (services, declared) -> (asset, profile, settings, activity) -> {
            profiles.add(profile);
            settingsSeen.add(settings);
            return impact(asset);
        };

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, recording);
            evaluator.registerCostResolver(TYPE, recording);

            evaluator.computeImpact(testAsset("a1", SMALL, AFTER), new TestActivity(RANGE));
            evaluator.computeCost(testAsset("a1", SMALL, AFTER), new TestActivity(RANGE));
        }

        assertEquals(List.of(SMALL, SMALL), profiles);
        assertEquals(List.of(AFTER, AFTER), settingsSeen);
    }

    @Test
    void computeImpact_infersNothing_andFailsOnAProfileLeftToInfer()
    {
        Profile inferable = new TestInferable("inferable");

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> impact(asset));

            WombatEvaluationException failure = assertThrows(
                WombatEvaluationException.class,
                () -> evaluator.computeImpact(testAsset("copy", inferable), new TestActivity(RANGE))
            );

            assertTrue(failure.getMessage().contains("its profile is not inferred"));
        }
    }

    @Test
    void computeActivity_handsTheResolverTheProfileAndTheSettingsOfTheAssetItIsHanded() throws WombatActivityException
    {
        List<Settings> resolvedWith = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, settings, range, filter) -> {
                resolvedWith.add(settings);
                return Optional.empty();
            });

            evaluator.computeActivity(testAsset("copy", SMALL, AFTER), HOURS, AssetFilter.none());
        }

        assertEquals(List.of(AFTER), resolvedWith);
    }

    @Test
    void report_tellsTheAssetsThatFailedOnceEach() throws WombatEvaluationException
    {
        /* Fails alike for the impact and the cost of each of a2's buckets */
        ProcessorFactory<WombatEvaluationResolver> failingForA2 = (services, declared) -> (asset, profile, settings, activity) -> {
            if (asset.id().equals("a2"))
                throw new WombatEvaluationException("forbidden to list nodes");
            return impact(asset);
        };

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1"), testAsset("a2"))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (resolved, profile, settings, range, filter) ->
                Optional.of(new AssetActivity(resolved, List.of(new TestActivity(RANGE), new TestActivity(RANGE))))
            );
            evaluator.registerImpactResolver(TYPE, failingForA2);
            evaluator.registerCostResolver(TYPE, failingForA2);

            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(4, report.evaluations().size());
            assertEquals(List.of(new AssetEvaluationFailure(testAsset("a2").identity(), "forbidden to list nodes")), report.failures());
        }
    }

    @Test
    void report_failsOnlyTheAssetWhoseActivityResolverCannotBeBuilt() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1"), testAsset("a2"))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> {
                if (asset.identity().id().equals("a2"))
                    throw new IllegalArgumentException("a2 sets no key");
                return (resolved, profile, settings, range, filter) -> Optional.of(new AssetActivity(resolved, List.of(new TestActivity(RANGE))));
            });
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> impact(asset));

            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(List.of(testAsset("a1").identity()), report.evaluations().stream().map(AssetEvaluation::assetIdentity).toList());
            assertEquals(List.of(new AssetEvaluationFailure(testAsset("a2").identity(), "a2 sets no key")), report.failures());
        }
    }

    @Test
    void report_tellsAFailureWithoutAMessageByItsException() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1"))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (resolved, profile, settings, range, filter) ->
                Optional.of(new AssetActivity(resolved, List.of(new TestActivity(RANGE))))
            );
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> {
                throw new IllegalStateException();
            });
            evaluator.registerCostResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> {
                throw new WombatEvaluationException("no price");
            });

            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(List.of("java.lang.IllegalStateException", "no price"), report.failures().stream().map(AssetEvaluationFailure::reason).toList());
        }
    }

    /* What the evaluations were made from, for the host to serve next to them without resolving it again */
    @Test
    void report_keepsTheActivityOfEachEvaluatedAsset() throws WombatEvaluationException
    {
        Asset active = testAsset("a1");
        Asset idle = testAsset("a2");
        AssetActivity activity = new AssetActivity(active.identity(), List.of(new TestActivity(RANGE)));
        AtomicInteger resolutions = new AtomicInteger();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(active, idle)), SERVICES)
            .registerActivityResolver(TYPE, (services, asset) -> (WombatActivityResolver) (resolved, profile, settings, range, filter) -> {
                resolutions.incrementAndGet();
                return resolved.equals(active.identity()) ? Optional.of(activity) : Optional.empty();
            })
            .registerImpactResolver(TYPE, (services, asset) -> (WombatEvaluationResolver) (evaluated, profile, settings, data) -> impact(evaluated)))
        {
            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(List.of(activity), report.activities());
            assertEquals(Optional.of(activity), report.activity(active.identity()));
            assertEquals(Optional.empty(), report.activity(idle.identity()));
            assertEquals(2, resolutions.get());
        }
    }

    @Test
    void report_resolvesTheActivityOnce_withTheProfilesTheAssetHadOverTheRange_andItsCurrentSettings() throws WombatEvaluationException
    {
        List<List<Versioned.Version<Profile>>> profiles = new CopyOnWriteArrayList<>();
        List<Settings> settingsResolved = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE, AFTER))), services(changingAt(hours(2)))))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, settings, range, filter) -> {
                profiles.add(profile.over(range).toList());
                settingsResolved.add(settings);
                return Optional.empty();
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(1, profiles.size());
        assertEquals(List.of(version(0, 2, SMALL), version(2, 4, LARGE)), profiles.getFirst());
        assertEquals(List.of(AFTER), settingsResolved);
    }

    @Test
    void report_evaluatesEachBucketWithTheProfileItHadThen_andTheCurrentSettings() throws WombatEvaluationException
    {
        Map<Instant, List<Object>> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE, AFTER))), services(changingAt(hours(2)))))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> {
                evaluated.put(activity.range().start(), List.of(profile, settings));
                return impact(asset);
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(
            hours(0), List.of(SMALL, AFTER),
            hours(1), List.of(SMALL, AFTER),
            hours(2), List.of(LARGE, AFTER),
            hours(3), List.of(LARGE, AFTER)
        ), evaluated);
    }

    @Test
    void report_givesABucketStraddlingAChangeTheVersionActiveAtItsMiddle() throws WombatEvaluationException
    {
        Map<Instant, Profile> evaluated = new ConcurrentHashMap<>();
        /* A change at 01:20 falls before the middle of the second bucket, 01:30; one at 02:40, after the third's */
        VersionHistory history = new TestHistory(
            new Versioned<>(LARGE, List.of(
                new Versioned.Version<>(TimeRange.between(T0, T0.plus(Duration.ofMinutes(80))), SMALL),
                new Versioned.Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(80)), T0.plus(Duration.ofMinutes(160))), LARGE),
                new Versioned.Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(160)), Instant.MAX), SMALL)
            )),
            SparseVersioned.empty()
        );

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), services(history)))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(hours(0), SMALL, hours(1), LARGE, hours(2), LARGE, hours(3), SMALL), evaluated);
    }

    @Test
    void report_evaluatesWithTheAssetAsItIsWhenThereIsNoHistory() throws WombatEvaluationException
    {
        Map<Instant, Profile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(hours(0), LARGE, hours(1), LARGE, hours(2), LARGE, hours(3), LARGE), evaluated);
    }

    @Test
    void report_evaluatesWithTheProfilesResolvedThen_andTheDeclaredOnesElsewhere() throws WombatEvaluationException
    {
        Map<Instant, Profile> evaluated = new ConcurrentHashMap<>();
        /* Left to infer until 02:00, when an edit declared a profile */
        Profile inferable = new TestInferable("inferable");
        VersionHistory history = new TestHistory(
            changing(hours(2), inferable, LARGE),
            new SparseVersioned<>(List.of(new Versioned.Version<>(TimeRange.between(T0, hours(2)), new ResolvedProfile(SMALL, TestOrigin.INFERRED_FOR_TEST, List.of()))))
        );

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE))), services(history)))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(hours(0), SMALL, hours(1), SMALL, hours(2), LARGE, hours(3), LARGE), evaluated);
    }

    @Test
    void report_failsTheBucketsWhoseProfileTheEvaluationResolverRejects() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE))), services(changingAt(hours(2)))))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> new WombatEvaluationResolver() {
                @Override
                public boolean acceptProfile(Profile profile)
                {
                    return LARGE.equals(profile);
                }

                @Override
                public AssetEvaluation resolve(AssetIdentity asset, Profile profile, Settings settings, ActivityData activity)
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
    void report_failsAnAssetWhoseHistoryCannotBeRead() throws WombatEvaluationException
    {
        VersionHistory history = new VersionHistory() {
            @Override
            public Versioned<Profile> profiles(Asset asset, TimeRange range)
            {
                throw new IllegalStateException("database unavailable");
            }

            @Override
            public SparseVersioned<ResolvedProfile> inferred(Asset asset, TimeRange range)
            {
                return SparseVersioned.empty();
            }

            @Override
            public void submit(Asset asset, ResolvedProfile resolved, Instant at) {}
        };

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), services(history)))
        {
            evaluator.registerActivityResolver(TYPE, hourly());

            EvaluationReport report = evaluator.report(HOURS, AssetFilter.none());

            assertEquals(List.of(), report.activities());
            assertEquals(1, report.failures().size());
            assertTrue(report.failures().getFirst().reason().contains("database unavailable"));
        }
    }

    /* Each report is handed its own versions, whatever runs alongside: a daily and an hourly report of one asset at once */
    @Test
    void report_handsEachConcurrentReportItsOwnVersions() throws Exception
    {
        TimeRange day = new TimeRange(T0, T0.plus(Duration.ofDays(1)), Duration.ofDays(1));
        TimeRange afternoon = new TimeRange(T0.plus(Duration.ofHours(12)), T0.plus(Duration.ofHours(14)), Duration.ofHours(1));
        CountDownLatch bothResolving = new CountDownLatch(2);
        Map<TimeRange, Profile> resolvedWith = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE))), services(changingAt(T0.plus(Duration.ofHours(13))))))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, settings, range, filter) -> {
                bothResolving.countDown();
                awaited(bothResolving, "The reports did not run at once");
                return Optional.of(new AssetActivity(identity, range.split().stream().map(bucket -> (ActivityData) new TestActivity(bucket)).toList()));
            });
            evaluator.registerImpactResolver(TYPE, (services, asset) -> (identity, profile, settings, activity) -> {
                resolvedWith.put(activity.range(), profile);
                return impact(identity);
            });

            CompletableFuture<Void> daily = CompletableFuture.runAsync(() -> report(evaluator, day));
            CompletableFuture<Void> hourly = CompletableFuture.runAsync(() -> report(evaluator, afternoon));
            CompletableFuture.allOf(daily, hourly).get(10, TimeUnit.SECONDS);
        }

        assertEquals(SMALL, resolvedWith.get(day.split().getFirst()));
        assertEquals(SMALL, resolvedWith.get(afternoon.split().getFirst()));
        assertEquals(LARGE, resolvedWith.get(afternoon.split().getLast()));
    }

    /* An asset evaluated outside of the context keeps its settings while a report forgets the assets it does not know */
    @Test
    void computeImpact_keepsTheSettingsOfItsAsset_whileAReportRuns() throws Exception
    {
        CountDownLatch reporting = new CountDownLatch(1);
        CountDownLatch computed = new CountDownLatch(1);
        List<Settings> evaluatedWith = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1"))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, settings, range, filter) -> {
                reporting.countDown();
                awaited(computed, "The impact was not computed during the report");
                return Optional.empty();
            });
            evaluator.registerImpactResolver(TYPE, (services, asset) -> (identity, profile, settings, activity) -> {
                evaluatedWith.add(settings);
                return impact(identity);
            });

            CompletableFuture<Void> report = CompletableFuture.runAsync(() -> report(evaluator, RANGE));
            assertTrue(reporting.await(5, TimeUnit.SECONDS));
            assertTrue(evaluator.computeImpact(testAsset("sandbox", SMALL, AFTER), new TestActivity(RANGE)).isPresent());
            computed.countDown();
            report.get(10, TimeUnit.SECONDS);
        }

        assertEquals(List.of(AFTER), evaluatedWith);
    }

    private static void report(AssetEvaluator evaluator, TimeRange range)
    {
        try {
            evaluator.report(range, AssetFilter.none());
        }
        catch (WombatEvaluationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void awaited(CountDownLatch latch, String failure)
    {
        try {
            if (!latch.await(5, TimeUnit.SECONDS))
                throw new AssertionError(failure);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure, e);
        }
    }

    private static Instant hours(long hours)
    {
        return T0.plus(Duration.ofHours(hours));
    }

    private static <T> Versioned.Version<T> version(long from, long to, T value)
    {
        return new Versioned.Version<>(new TimeRange(hours(from), hours(to), Duration.ofHours(1)), value);
    }

    private static WombatServices services(VersionHistory history)
    {
        return new WombatServices(SERVICES.secrets(), SERVICES.metrics(), SERVICES.terms(), SERVICES.settings(), history);
    }

    /**
     * A history where the declared profile goes from {@link #SMALL} to {@link #LARGE} at {@code profileChange}, with
     * nothing resolved.
     */
    private static VersionHistory changingAt(Instant profileChange)
    {
        return new TestHistory(changing(profileChange, SMALL, LARGE), SparseVersioned.empty());
    }

    private static <T> Versioned<T> changing(Instant at, T before, T after)
    {
        if (at == null)
            return Versioned.of(after);
        return new Versioned<>(after, List.of(
            new Versioned.Version<>(TimeRange.between(T0, at), before),
            new Versioned.Version<>(TimeRange.between(at, Instant.MAX), after)
        ));
    }

    private static AssetImpact impact(AssetIdentity identity)
    {
        return new AssetImpact(identity, Footprint.sum(List.of()), List.of(), ImpactProvider.BOAVIZTA, RANGE);
    }

    /**
     * Resolves one activity per bucket.
     */
    private static ProcessorFactory<WombatActivityResolver> hourly()
    {
        return (services, declared) -> (asset, profile, settings, range, filter) -> {
            List<ActivityData> activity = range.split().stream()
                .map(bucket -> (ActivityData) new TestActivity(bucket))
                .toList();
            return Optional.of(new AssetActivity(asset, activity));
        };
    }

    private static ProcessorFactory<WombatEvaluationResolver> recordingProfiles(List<Profile> evaluated)
    {
        return (services, declared) -> (asset, profile, settings, activity) -> {
            evaluated.add(profile);
            return mock(AssetEvaluation.class);
        };
    }

    private static ProcessorFactory<WombatEvaluationResolver> recordingBuckets(Map<Instant, Profile> evaluated)
    {
        return (services, declared) -> (asset, profile, settings, activity) -> {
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

    private static Asset testAsset(String id)
    {
        return testAsset(id, NO_PROFILE);
    }

    private static Asset testAsset(String id, Profile profile)
    {
        return testAsset(id, profile, Settings.NONE);
    }

    private static Asset testAsset(String id, Profile profile, Settings settings)
    {
        return Asset.of(AssetIdentity.of(id, "env", TYPE), TYPE, profile, settings);
    }

    /** The profile of an asset whose profile plays no part in a test. */
    private static final Profile NO_PROFILE = new TestProfile("none");

    /** Resolves no activity: only which assets it was handed, and whether it was closed, matter here. */
    private static final class RecordingResolver implements WombatActivityResolver, AutoCloseable
    {
        private final List<String> resolved = Collections.synchronizedList(new ArrayList<>());
        private final AtomicInteger closed = new AtomicInteger();

        @Override
        public Optional<AssetActivity> resolve(AssetIdentity asset, Versioned<Profile> profile, Settings settings, TimeRange range, AssetFilter filter)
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

    private record TestProfile(String name) implements Profile {}

    private record TestSettings(String scope) implements Settings {}

    /** A profile left to infer, which no profile-resolver is asked for here: the evaluator only reads what was resolved. */
    private record TestInferable(String name) implements InferableProfile {}

    /** Tells the same versions whatever the asset and the range; the evaluator submits nothing. */
    private record TestHistory(Versioned<Profile> declared, SparseVersioned<ResolvedProfile> resolved) implements VersionHistory
    {
        @Override
        public Versioned<Profile> profiles(Asset asset, TimeRange range)
        {
            return this.declared;
        }

        @Override
        public SparseVersioned<ResolvedProfile> inferred(Asset asset, TimeRange range)
        {
            return this.resolved;
        }

        @Override
        public void submit(Asset asset, ResolvedProfile resolved, Instant at)
        {
            throw new AssertionError("The evaluator submits nothing");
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
}
