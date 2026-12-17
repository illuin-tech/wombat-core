package tech.illuin.wombat.core.evaluation;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedCloudServerProfile;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AssetEvaluatorTest
{
    private static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "test", ActivityRegime.MODELED, ServiceFamily.LLM);
    private static final WombatServices SERVICES = new WombatServices(
        SecretResolver.standard(),
        new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)),
        TermResolver.DIRECT,
        Map.of()
    );
    private static final TimeRange RANGE = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1_000));

    /* Four hourly buckets, for the tests on versions */
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final TimeRange HOURS = new TimeRange(T0, T0.plus(Duration.ofHours(4)), Duration.ofHours(1));
    private static final AssetProfile SMALL = new TestProfile("small");
    private static final AssetProfile LARGE = new TestProfile("large");
    private static final Settings BEFORE = new TestSettings("before");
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
    void report_evaluatesWithTheInferredProfile() throws WombatEvaluationException
    {
        AssetProfile inferred = new TestProfile("inferred");
        List<AssetProfile> evaluated = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(evaluated));
            evaluator.registerCostResolver(TYPE, recordingProfiles(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> (resolved, declared, settings) -> inferred);

            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(List.of(inferred, inferred), evaluated);
    }

    @Test
    void report_keepsTheDeclaredProfileWhenNoProfileResolverAcceptsIt() throws WombatEvaluationException
    {
        List<AssetProfile> evaluated = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> new WombatProfileResolver() {
                @Override
                public boolean accept(Asset candidate)
                {
                    return false;
                }

                @Override
                public AssetProfile resolve(AssetIdentity identity, AssetProfile declared, Settings settings)
                {
                    throw new AssertionError("A resolver rejecting the asset is not asked");
                }
            });

            evaluator.report(RANGE, AssetFilter.none());
        }

        assertEquals(List.of(SMALL), evaluated);
    }

    @Test
    void report_failsOnlyThisAssetWhenItsProfileResolverCannotBeBuilt() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), SERVICES))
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
    void computeImpact_tellsWhereAnInferredProfileComesFrom() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> impact(asset));

            AssetImpact impact = (AssetImpact) evaluator.computeImpact(testAsset("a1"), new TestInferredProfile(), new TestActivity(RANGE)).orElseThrow();

            assertEquals(TestOrigin.INFERRED_FOR_TEST, impact.profileOrigin());
            assertEquals(List.of("a slice"), impact.warnings());
        }
    }

    @Test
    void computeImpact_keepsTheWarningsOfTheImpact_afterThoseOfAnInferredProfile() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> new AssetImpact(
                asset, Footprint.sum(List.of()), List.of(), ImpactProvider.BOAVIZTA, RANGE, ProfileOrigin.DECLARED, List.of("a service left out")
            ));

            AssetImpact impact = (AssetImpact) evaluator.computeImpact(testAsset("a1"), new TestInferredProfile(), new TestActivity(RANGE)).orElseThrow();

            assertEquals(List.of("a slice", "a service left out"), impact.warnings());
        }
    }

    @Test
    void computeImpact_tellsADeclaredProfileIsDeclared() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> impact(asset));

            AssetImpact impact = (AssetImpact) evaluator.computeImpact(testAsset("a1"), SMALL, new TestActivity(RANGE)).orElseThrow();

            assertEquals(ProfileOrigin.DECLARED, impact.profileOrigin());
            assertEquals(List.of(), impact.warnings());
        }
    }

    @Test
    void computeImpactAndCost_evaluateWithTheProfileInferredNow_andTheAssetsSettings() throws WombatEvaluationException
    {
        AssetProfile inferable = new TestProfile("inferable");
        List<AssetProfile> profiles = new CopyOnWriteArrayList<>();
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
            evaluator.registerProfileResolver(TYPE, (services, asset) -> (identity, declared, settings) -> inferable.equals(declared) && AFTER.equals(settings) ? LARGE : SMALL);

            evaluator.computeImpact(testAsset("a1", inferable, AFTER), inferable, new TestActivity(RANGE));
            evaluator.computeCost(testAsset("a1", inferable, AFTER), inferable, new TestActivity(RANGE));
        }

        assertEquals(List.of(LARGE, LARGE), profiles);
        assertEquals(List.of(AFTER, AFTER), settingsSeen);
    }

    @Test
    void computeActivity_handsTheResolverTheProfileAndTheSettingsOfTheAssetItIsHanded() throws WombatActivityException
    {
        List<Versioned<Settings>> resolvedWith = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, settings, range, filter) -> {
                resolvedWith.add(settings);
                return Optional.empty();
            });

            evaluator.computeActivity(testAsset("copy", SMALL, AFTER), SMALL, HOURS, AssetFilter.none());
        }

        assertEquals(List.of(Versioned.of(AFTER)), resolvedWith);
    }

    @Test
    void report_tellsTheAssetsThatFailedOnceEach() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1"), testAsset("a2"))), SERVICES))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (resolved, profile, settings, range, filter) ->
                Optional.of(new AssetActivity(resolved, List.of(new TestActivity(RANGE), new TestActivity(RANGE))))
            );
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> impact(asset));
            evaluator.registerCostResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> impact(asset));
            evaluator.registerProfileResolver(TYPE, (services, declared) -> new WombatProfileResolver() {
                @Override
                public boolean accept(Asset candidate)
                {
                    return candidate.identity().id().equals("a2");
                }

                @Override
                public AssetProfile resolve(AssetIdentity identity, AssetProfile declared, Settings settings) throws WombatEvaluationException
                {
                    throw new WombatEvaluationException("forbidden to list nodes");
                }
            });

            EvaluationReport report = evaluator.report(RANGE, AssetFilter.none());

            assertEquals(4, report.evaluations().size());
            assertEquals(List.of(new AssetEvaluationFailure(testAsset("a2").identity(), "forbidden to list nodes")), report.failures());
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
    void report_resolvesTheActivityOnce_withWhatTheAssetHadOverTheRange() throws WombatEvaluationException
    {
        List<List<Versioned.Version<AssetProfile>>> profiles = new CopyOnWriteArrayList<>();
        List<List<Versioned.Version<Settings>>> settingsResolved = new CopyOnWriteArrayList<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE, AFTER))), SERVICES, changingAt(hours(2), hours(1))))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, settings, range, filter) -> {
                profiles.add(profile.over(range).toList());
                settingsResolved.add(settings.over(range).toList());
                return Optional.empty();
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(1, profiles.size());
        assertEquals(List.of(version(0, 2, SMALL), version(2, 4, LARGE)), profiles.getFirst());
        assertEquals(List.of(version(0, 1, BEFORE), version(1, 4, AFTER)), settingsResolved.getFirst());
    }

    @Test
    void report_evaluatesEachBucketWithTheProfileAndTheSettingsItHadThen() throws WombatEvaluationException
    {
        Map<Instant, List<Object>> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE, AFTER))), SERVICES, changingAt(hours(2), hours(1))))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> (asset, profile, settings, activity) -> {
                evaluated.put(activity.range().start(), List.of(profile, settings));
                return impact(asset);
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(
            hours(0), List.of(SMALL, BEFORE),
            hours(1), List.of(SMALL, AFTER),
            hours(2), List.of(LARGE, AFTER),
            hours(3), List.of(LARGE, AFTER)
        ), evaluated);
    }

    @Test
    void report_givesABucketStraddlingAChangeTheVersionActiveAtItsMiddle() throws WombatEvaluationException
    {
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();
        /* A change at 01:20 falls before the middle of the second bucket, 01:30; one at 02:40, after the third's */
        VersionHistory history = new VersionHistory() {
            @Override
            public Versioned<AssetProfile> profiles(Asset asset, TimeRange range)
            {
                return new Versioned<>(LARGE, List.of(
                    new Versioned.Version<>(TimeRange.between(T0, T0.plus(Duration.ofMinutes(80))), SMALL),
                    new Versioned.Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(80)), T0.plus(Duration.ofMinutes(160))), LARGE),
                    new Versioned.Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(160)), Instant.MAX), SMALL)
                ));
            }
        };

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), SERVICES, history))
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
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE))), SERVICES, VersionHistory.CURRENT))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(hours(0), LARGE, hours(1), LARGE, hours(2), LARGE, hours(3), LARGE), evaluated);
    }

    @Test
    void report_evaluatesWithTheProfilesRecordedAsInferred_andInfersTheOthersNow_oncePerDeclaration() throws WombatEvaluationException
    {
        AssetProfile inferable = new TestProfile("inferable");
        AtomicInteger inferences = new AtomicInteger();
        Map<Instant, AssetProfile> evaluated = new ConcurrentHashMap<>();
        /* Recorded until 02:00, when an edit left nothing recorded since */
        VersionHistory history = new VersionHistory() {
            @Override
            public Versioned<Optional<AssetProfile>> inferred(Asset asset, TimeRange range)
            {
                return new Versioned<>(Optional.empty(), List.of(
                    new Versioned.Version<>(TimeRange.between(T0, hours(2)), Optional.of(SMALL)),
                    new Versioned.Version<>(TimeRange.between(hours(2), Instant.MAX), Optional.empty())
                ));
            }
        };

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", inferable))), SERVICES, history))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingBuckets(evaluated));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> (identity, declared, settings) -> {
                inferences.incrementAndGet();
                return LARGE;
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(Map.of(hours(0), SMALL, hours(1), SMALL, hours(2), LARGE, hours(3), LARGE), evaluated);
        assertEquals(1, inferences.get());
    }

    @Test
    void report_infersAgain_whenTheSettingsChange() throws WombatEvaluationException
    {
        List<Settings> inferredFrom = new CopyOnWriteArrayList<>();
        AssetProfile inferable = new TestProfile("inferable");

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", inferable, AFTER))), SERVICES, changingAt(null, hours(2))))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, recordingProfiles(new CopyOnWriteArrayList<>()));
            evaluator.registerProfileResolver(TYPE, (services, asset) -> (identity, declared, settings) -> {
                inferredFrom.add(settings);
                return LARGE;
            });

            evaluator.report(HOURS, AssetFilter.none());
        }

        assertEquals(List.of(BEFORE, AFTER), inferredFrom);
    }

    @Test
    void report_failsTheBucketsWhoseProfileTheEvaluationResolverRejects() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", LARGE))), SERVICES, changingAt(hours(2), null)))
        {
            evaluator.registerActivityResolver(TYPE, hourly());
            evaluator.registerImpactResolver(TYPE, (services, declared) -> new WombatEvaluationResolver() {
                @Override
                public boolean acceptProfile(AssetProfile profile)
                {
                    return LARGE.equals(profile);
                }

                @Override
                public AssetEvaluation resolve(AssetIdentity asset, AssetProfile profile, Settings settings, ActivityData activity)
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
            public Versioned<AssetProfile> profiles(Asset asset, TimeRange range)
            {
                throw new IllegalStateException("database unavailable");
            }
        };

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL))), SERVICES, history))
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
        Map<TimeRange, Settings> resolvedWith = new ConcurrentHashMap<>();

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of(testAsset("a1", SMALL, AFTER))), SERVICES, changingAt(null, T0.plus(Duration.ofHours(13)))))
        {
            evaluator.registerActivityResolver(TYPE, (services, asset) -> (identity, profile, settings, range, filter) -> {
                bothResolving.countDown();
                awaited(bothResolving, "The reports did not run at once");
                range.split().forEach(bucket -> resolvedWith.put(bucket, settings.at(bucket)));
                return Optional.empty();
            });

            CompletableFuture<Void> daily = CompletableFuture.runAsync(() -> report(evaluator, day));
            CompletableFuture<Void> hourly = CompletableFuture.runAsync(() -> report(evaluator, afternoon));
            CompletableFuture.allOf(daily, hourly).get(10, TimeUnit.SECONDS);
        }

        assertEquals(BEFORE, resolvedWith.get(day.split().getFirst()));
        assertEquals(BEFORE, resolvedWith.get(afternoon.split().getFirst()));
        assertEquals(AFTER, resolvedWith.get(afternoon.split().getLast()));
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
            assertTrue(evaluator.computeImpact(testAsset("sandbox", SMALL, AFTER), SMALL, new TestActivity(RANGE)).isPresent());
            computed.countDown();
            report.get(10, TimeUnit.SECONDS);
        }

        assertEquals(List.of(AFTER), evaluatedWith);
    }

    @Test
    void recordProfile_tellsWhatTheResolverInfersNow_inTheNeutralForm() throws WombatEvaluationException
    {
        AssetProfile inferable = new TestProfile("inferable");
        TestInferredCloud inferred = new TestInferredCloud(ServerProviderId.of("aws"), CloudInstanceId.of("m5.large"), Country.FRANCE, Lifetime.ofYears(4), 3);

        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            evaluator.registerProfileResolver(TYPE, (services, asset) -> (identity, declared, settings) -> inferable.equals(declared) ? inferred : declared);

            RecordedCloudServerProfile recorded = assertInstanceOf(RecordedCloudServerProfile.class, evaluator.recordProfile(testAsset("a1", inferable)).orElseThrow());

            assertEquals(CloudInstanceId.of("m5.large"), recorded.instanceType());
            assertEquals(3, recorded.nodeCount());
            assertEquals(Optional.empty(), evaluator.recordProfile(testAsset("a2", SMALL)));
        }
    }

    @Test
    void recordProfile_tellsNothing_forAnAssetNoResolverAccepts() throws WombatEvaluationException
    {
        try (AssetEvaluator evaluator = new AssetEvaluator(contextOf(List.of()), SERVICES))
        {
            assertEquals(Optional.empty(), evaluator.recordProfile(testAsset("a1", SMALL)));
        }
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

    /**
     * A history where the profile goes from {@link #SMALL} to {@link #LARGE} at {@code profileChange}, and the settings
     * from {@link #BEFORE} to {@link #AFTER} at {@code settingsChange}: never when {@code null}.
     */
    private static VersionHistory changingAt(Instant profileChange, Instant settingsChange)
    {
        return new VersionHistory() {
            @Override
            public Versioned<AssetProfile> profiles(Asset asset, TimeRange range)
            {
                return changing(profileChange, SMALL, LARGE);
            }

            @Override
            public Versioned<Settings> settings(Asset asset, TimeRange range)
            {
                return changing(settingsChange, BEFORE, AFTER);
            }
        };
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

    private static ProcessorFactory<WombatEvaluationResolver> recordingProfiles(List<AssetProfile> evaluated)
    {
        return (services, declared) -> (asset, profile, settings, activity) -> {
            evaluated.add(profile);
            return mock(AssetEvaluation.class);
        };
    }

    private static ProcessorFactory<WombatEvaluationResolver> recordingBuckets(Map<Instant, AssetProfile> evaluated)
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

    private static Asset testAsset(String id, AssetProfile profile)
    {
        return testAsset(id, profile, Settings.NONE);
    }

    private static Asset testAsset(String id, AssetProfile profile, Settings settings)
    {
        return Asset.of(AssetIdentity.of(id, "env", TYPE), TYPE, profile, settings);
    }

    /** The profile of an asset whose profile plays no part in a test. */
    private static final AssetProfile NO_PROFILE = new TestProfile("none");

    /** Resolves no activity: only which assets it was handed, and whether it was closed, matter here. */
    private static final class RecordingResolver implements WombatActivityResolver, AutoCloseable
    {
        private final List<String> resolved = Collections.synchronizedList(new ArrayList<>());
        private final AtomicInteger closed = new AtomicInteger();

        @Override
        public Optional<AssetActivity> resolve(AssetIdentity asset, Versioned<AssetProfile> profile, Versioned<Settings> settings, TimeRange range, AssetFilter filter)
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

    private record TestSettings(String scope) implements Settings {}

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

    /** A cloud server profile a module infers, as a profile-resolver tells it. */
    private record TestInferredCloud(ServerProviderId provider, CloudInstanceId instanceType, Country location, Lifetime lifespan, int nodeCount)
        implements CloudServerProfile, InferredProfile
    {
        @Override
        public ProfileOrigin origin()
        {
            return TestOrigin.INFERRED_FOR_TEST;
        }

        @Override
        public List<String> warnings()
        {
            return List.of();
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
