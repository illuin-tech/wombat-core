package tech.illuin.wombat.module.llm_openrouter.activity;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterSettings;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterProfile;
import tech.illuin.wombat.module.llm_openrouter.catalog.OpenRouterCatalog;
import tech.illuin.wombat.module.llm_openrouter.connector.OpenRouterClient;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsQuery;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsQuery.Filter;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse.Row;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.module.Settings;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

/**
 * Reads the tokens and requests per model from OpenRouter's analytics, on demand. A model is named by its permaslug,
 * as analytics name it, followed by its variant for a variant's traffic, e.g. {@code …-20261117:batch}.
 * <p>
 * Analytics count by the minute at the finest: a range is split into slots only when its buckets fall whole into them.
 */
public class LLMOpenRouterActivityResolver implements WombatActivityResolver
{
    private final OpenRouterClient client;
    private final TermResolver terms;

    /* No raw-only metric, which would change what total_usage counts */
    private static final List<String> METRICS = List.of("tokens_prompt", "cached_tokens", "tokens_completion", "request_count", "total_usage");
    /* The currency OpenRouter reports its spend in */
    private static final Currency CURRENCY = Currency.getInstance("USD");
    /* Raw generations, which hourly and minute buckets read, are served 31 days at a time at most */
    private static final Duration MAX_WINDOW = Duration.ofDays(31);
    private static final int LIMIT = 10_000;

    private static final Logger logger = LoggerFactory.getLogger(LLMOpenRouterActivityResolver.class);

    public LLMOpenRouterActivityResolver(OpenRouterClient client, TermResolver terms)
    {
        this.client = client;
        this.terms = terms;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof LLMOpenRouterSettings;
    }

    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<AssetProfile> profile, Versioned<Settings> settings, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        List<ActivityData> activities = new ArrayList<>();
        for (Versioned.Version<LLMOpenRouterProfile> version : profile.as(LLMOpenRouterProfile.class).over(range).toList())
            this.resolve(identity, version.value(), version.range(), filter).ifPresent(activity -> activities.addAll(activity.activity()));
        return activities.isEmpty() ? Optional.empty() : Optional.of(new AssetActivity(identity, activities));
    }

    /**
     * Resolves the activity over {@code range}, over which the asset declared {@code profile}.
     */
    private Optional<AssetActivity> resolve(AssetIdentity identity, LLMOpenRouterProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        BucketWidth width = BucketWidth.of(range);
        Set<String> filteredServiceIds = filter == null ? Set.of() : filter.filterServiceIds(identity);
        Set<String> profileModels = new LinkedHashSet<>();
        for (ModelId model : profile.models())
        {
            Optional<TermResolution> resolution = this.terms.resolve(model, LLMOpenRouterModule.VOCABULARY);
            if (resolution.isPresent())
                profileModels.add(resolution.get().term().key());
            else
                logger.warn("OpenRouter lists no model {} of asset {}, the model is left out", model, identity.id());
        }
        /* A profile whose models OpenRouter lists none of has nothing to query, rather than every model */
        if (!profile.models().isEmpty() && profileModels.isEmpty())
            return Optional.empty();
        Predicate<String> kept = key -> keeps(profileModels, key) && (filteredServiceIds.isEmpty() || filteredServiceIds.contains(key));
        Set<String> permaslugs = (filteredServiceIds.isEmpty() ? profileModels.stream() : filteredServiceIds.stream().filter(kept))
            .map(OpenRouterCatalog::permaslug)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        if (permaslugs.isEmpty() && !(profileModels.isEmpty() && filteredServiceIds.isEmpty()))
            return Optional.empty();

        Map<String, Map<Long, Traffic>> traffic = this.traffic(identity, profile, permaslugs, range, width);

        List<TimeRange> slots = range.split();
        long rangeStart = toEpochMs(range.start());
        long resolutionMs = range.resolution().toMillis();

        Map<Long, Map<String, Traffic>> trafficPerSlot = new HashMap<>();
        traffic.forEach((model, perBucket) -> {
            if (!kept.test(model))
                return;
            perBucket.forEach((bucketStart, bucket) -> {
                long slotIndex = Math.clamp(Math.floorDiv(bucketStart - rangeStart, resolutionMs), 0, slots.size() - 1);
                trafficPerSlot.computeIfAbsent(rangeStart + slotIndex * resolutionMs, s -> new LinkedHashMap<>())
                    .merge(model, bucket, Traffic::plus);
            });
        });

        List<ActivityData> activities = slots.stream()
            .map(slot -> resolveSlot(profile, slot, trafficPerSlot))
            .flatMap(Optional::stream)
            .toList();

        return activities.isEmpty()
            ? Optional.empty()
            : Optional.of(new AssetActivity(identity, activities));
    }

    private static Optional<ActivityData> resolveSlot(LLMOpenRouterProfile profile, TimeRange range, Map<Long, Map<String, Traffic>> trafficPerSlot)
    {
        Map<String, Traffic> trafficPerModel = trafficPerSlot.getOrDefault(toEpochMs(range.start()), Map.of());
        if (trafficPerModel.isEmpty())
            return Optional.empty();

        Map<String, LLMServiceActivity> activities = new LinkedHashMap<>();
        trafficPerModel.forEach((model, traffic) -> activities.put(model, new LLMServiceActivity(
            ModelProviderId.of(LLMOpenRouterModule.VOCABULARY, OpenRouterCatalog.author(model)),
            ModelId.of(LLMOpenRouterModule.VOCABULARY, model),
            profile.location(),
            traffic.tokens(),
            traffic.requests(),
            traffic.spend()
        )));

        return Optional.of(new LLMActivityData(ActivityRegime.MEASURED, range, activities));
    }

    /**
     * @return the traffic of each model, by the start of its buckets in epoch milliseconds
     */
    private Map<String, Map<Long, Traffic>> traffic(AssetIdentity identity, LLMOpenRouterProfile profile, Set<String> models, TimeRange range, BucketWidth width) throws WombatActivityException
    {
        String assetId = identity.id();
        logger.debug("Fetching OpenRouter analytics for asset {} over [{}, {}) with {} buckets", assetId, range.start(), range.end(), width.granularity);

        Map<String, Map<Long, Traffic>> traffic = new TreeMap<>();
        try {
            for (Instant start = range.start(); start.isBefore(range.end()); start = start.plus(MAX_WINDOW))
            {
                Instant end = start.plus(MAX_WINDOW).isBefore(range.end()) ? start.plus(MAX_WINDOW) : range.end();
                for (Row row : this.rows(profile, models, start, end, width))
                {
                    if (row.model() == null || row.bucket() == null)
                        continue;
                    traffic.computeIfAbsent(OpenRouterCatalog.key(row.model(), row.variant()), m -> new TreeMap<>())
                        .merge(bucketStart(row.bucket()), Traffic.of(row), Traffic::plus);
                }
            }
        }
        catch (FeignException.Forbidden e) {
            throw new WombatActivityException("OpenRouter analytics refused the key of asset " + assetId + ", which must be a management key: " + e.getMessage(), e);
        }
        catch (FeignException | MissingSecretException e) {
            throw new WombatActivityException("OpenRouter analytics query failed for asset " + assetId + ": " + e.getMessage(), e);
        }
        return traffic;
    }

    /**
     * @return the rows of {@code [start, end)}, the window halved on bucket boundaries for as long as the limit
     *         truncates them
     */
    private List<Row> rows(LLMOpenRouterProfile profile, Set<String> models, Instant start, Instant end, BucketWidth width) throws WombatActivityException
    {
        AnalyticsResponse response = this.client.query(query(profile, models, start, end, width));
        if (response == null || response.data() == null || response.data().data() == null)
            return List.of();
        if (response.data().metadata() == null || !response.data().metadata().truncated())
            return response.data().data();

        long buckets = Duration.between(start, end).dividedBy(width.duration);
        if (buckets < 2)
            throw new WombatActivityException("OpenRouter analytics still truncate one " + width.granularity + " from " + start + " at " + LIMIT + " rows");
        Instant middle = start.plus(width.duration.multipliedBy(buckets / 2));
        logger.debug("OpenRouter analytics truncated [{}, {}), querying its halves", start, end);
        List<Row> rows = new ArrayList<>(this.rows(profile, models, start, middle, width));
        rows.addAll(this.rows(profile, models, middle, end, width));
        return rows;
    }

    /* A model of the profile keeps its variants' traffic too, a variant only its own */
    private static boolean keeps(Set<String> profileModels, String key)
    {
        return profileModels.isEmpty() || profileModels.contains(key) || profileModels.contains(OpenRouterCatalog.permaslug(key));
    }

    /**
     * @param permaslugs the models the query is restricted to, all models when empty
     */
    private static AnalyticsQuery query(LLMOpenRouterProfile profile, Set<String> permaslugs, Instant start, Instant end, BucketWidth width)
    {
        List<Filter> filters = new ArrayList<>();
        if (!permaslugs.isEmpty())
            filters.add(Filter.in("model", List.copyOf(permaslugs)));
        if (!profile.workspaceIds().isEmpty())
            filters.add(Filter.in("workspace", profile.workspaceIds()));
        if (!profile.apiKeyIds().isEmpty())
            filters.add(Filter.in("api_key_id", profile.apiKeyIds()));

        return new AnalyticsQuery(
            METRICS,
            List.of("model", "variant"),
            filters,
            new AnalyticsQuery.TimeRange(start.toString(), end.toString()),
            width.granularity,
            LIMIT
        );
    }

    /* A bucket is served as a timestamp, or as a date for daily ones */
    private static long bucketStart(String bucket)
    {
        if (bucket.length() == 10)
            return LocalDate.parse(bucket).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        return Instant.parse(bucket).toEpochMilli();
    }

    /**
     * @param tokens   with OpenAI's conventions: the prompt counts its cached part, the completion its reasoning
     * @param requests as counted by OpenRouter
     * @param spend    as OpenRouter bills it, {@link Money#NONE} when not served
     */
    private record Traffic(
        TokenUsage tokens,
        long requests,
        Money spend
    ) {
        static Traffic of(Row row)
        {
            return new Traffic(
                TokenUsage.of(INPUT, row.tokensPrompt()).with(CACHED_INPUT, row.cachedTokens()).with(OUTPUT, row.tokensCompletion()),
                row.requestCount(),
                row.totalUsage() == null ? Money.NONE : Money.of(row.totalUsage().doubleValue(), CURRENCY)
            );
        }

        Traffic plus(Traffic other)
        {
            return new Traffic(this.tokens.plus(other.tokens), this.requests + other.requests, this.spend.plus(other.spend));
        }
    }

    enum BucketWidth
    {
        DAY("day", Duration.ofDays(1)),
        HOUR("hour", Duration.ofHours(1)),
        MINUTE("minute", Duration.ofMinutes(1)),
        ;

        private final String granularity;
        private final Duration duration;

        BucketWidth(String granularity, Duration duration)
        {
            this.granularity = granularity;
            this.duration = duration;
        }

        /**
         * @return the widest buckets that fall whole into the slots of {@code range}, declared widest first; hourly ones
         *         for a range of one slot, which every bucket goes to whatever its start
         */
        static BucketWidth of(TimeRange range) throws WombatActivityException
        {
            for (BucketWidth width : values())
            {
                if (width.fits(range))
                    return width;
            }
            if (range.resolution().equals(Duration.between(range.start(), range.end())))
                return HOUR;
            throw new WombatActivityException(
                "OpenRouter analytics count by the minute at the finest, from the start of a minute: they cannot be split into slots of "
                    + range.resolution() + " from " + range.start()
            );
        }

        private boolean fits(TimeRange range)
        {
            long millis = this.duration.toMillis();
            return range.resolution().toMillis() % millis == 0 && toEpochMs(range.start()) % millis == 0;
        }
    }
}
