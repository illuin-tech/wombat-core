package tech.illuin.wombat.module.llm_openai.activity;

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
import tech.illuin.wombat.core.activity.llm.TokenKind;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIModule;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIProfile;
import tech.illuin.wombat.module.llm_openai.LLMOpenAISettings;
import tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient;
import tech.illuin.wombat.module.llm_openai.connector.model.OpenAIUsageReport;

import java.time.Duration;
import java.util.*;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;
import static tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient.COMPLETIONS;
import static tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient.EMBEDDINGS;

public class LLMOpenAIActivityResolver implements WombatActivityResolver
{
    private final OpenAIUsageClient client;

    private static final Logger logger = LoggerFactory.getLogger(LLMOpenAIActivityResolver.class);

    public LLMOpenAIActivityResolver(OpenAIUsageClient client)
    {
        this.client = client;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof LLMOpenAISettings;
    }

    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<Profile> profile, Settings settings, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        List<ActivityData> activities = new ArrayList<>();
        for (Versioned.Version<LLMOpenAIProfile> version : profile.as(LLMOpenAIProfile.class).over(range).toList())
            this.resolve(identity, version.value(), version.range(), filter).ifPresent(activity -> activities.addAll(activity.activity()));

        return activities.isEmpty() ? Optional.empty() : Optional.of(new AssetActivity(identity, activities));
    }

    /**
     * Resolves the activity over {@code range}, over which the asset declared {@code profile}.
     */
    private Optional<AssetActivity> resolve(AssetIdentity identity, LLMOpenAIProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        Map<String, Map<Long, ModelUsage>> usage = this.usage(identity.id(), profile, range, BucketWidth.forResolution(range.resolution()));
        Set<String> filteredServiceIds = filter == null ? Set.of() : filter.filterServiceIds(identity);

        List<TimeRange> slots = range.split();
        if (slots.isEmpty())
            return Optional.empty();
        long rangeStart = toEpochMs(range.start());
        long resolutionMs = range.resolution().toMillis();

        Map<Long, Map<String, ModelUsage>> usagePerSlot = new HashMap<>();
        usage.forEach((model, perBucket) -> {
            if (!filteredServiceIds.isEmpty() && !filteredServiceIds.contains(model))
                return;
            perBucket.forEach((bucketStart, modelUsage) -> {
                long slotIndex = Math.clamp(Math.floorDiv(bucketStart - rangeStart, resolutionMs), 0, slots.size() - 1);
                usagePerSlot.computeIfAbsent(rangeStart + slotIndex * resolutionMs, s -> new LinkedHashMap<>())
                    .merge(model, modelUsage, ModelUsage::plus);
            });
        });

        List<ActivityData> activities = slots.stream()
            .map(slot -> resolveSlot(profile, slot, usagePerSlot.getOrDefault(toEpochMs(slot.start()), Map.of())))
            .flatMap(Optional::stream)
            .toList();

        return activities.isEmpty()
            ? Optional.empty()
            : Optional.of(new AssetActivity(identity, activities));
    }

    private Map<String, Map<Long, ModelUsage>> usage(String assetId, LLMOpenAIProfile profile, TimeRange range, BucketWidth width) throws WombatActivityException
    {
        logger.debug("Fetching OpenAI usage for asset {} over [{}, {}) with {} buckets", assetId, range.start(), range.end(), width.code);
        Map<String, Map<Long, ModelUsage>> usage = new TreeMap<>();
        try {
            for (String kind : List.of(COMPLETIONS, EMBEDDINGS))
                this.collect(kind, profile, range, width, usage);
        }
        catch (FeignException | MissingSecretException e) {
            throw new WombatActivityException("OpenAI usage report failed for asset " + assetId + ": " + e.getMessage(), e);
        }
        return usage;
    }

    /**
     * Adds every page of the {@code kind} report to {@code usage}.
     */
    private void collect(String kind, LLMOpenAIProfile profile, TimeRange range, BucketWidth width, Map<String, Map<Long, ModelUsage>> usage)
    {
        String page = null;
        do {
            OpenAIUsageReport report = this.client.usage(
                kind,
                range.start().getEpochSecond(),
                range.end().getEpochSecond(),
                width.code,
                width.limit,
                nullIfEmpty(profile.models()),
                nullIfEmpty(profile.projectIds()),
                nullIfEmpty(profile.apiKeyIds()),
                page
            );
            if (report == null || report.data() == null)
                break;

            for (OpenAIUsageReport.Bucket bucket : report.data())
            {
                if (bucket.results() == null)
                    continue;
                long bucketStart = bucket.startTime() * 1000;
                for (OpenAIUsageReport.Result result : bucket.results())
                {
                    if (result.model() == null || result.model().isBlank())
                        continue;
                    usage.computeIfAbsent(result.model(), model -> new TreeMap<>())
                        .merge(bucketStart, new ModelUsage(tokens(result), result.modelRequests()), ModelUsage::plus);
                }
            }
            page = report.hasMore() ? report.nextPage() : null;
        }
        while (page != null && !page.isBlank());
    }

    private static Optional<ActivityData> resolveSlot(LLMOpenAIProfile profile, TimeRange range, Map<String, ModelUsage> usage)
    {
        if (usage.isEmpty())
            return Optional.empty();

        Map<String, LLMServiceActivity> activities = new LinkedHashMap<>();
        usage.forEach((model, modelUsage) -> activities.put(model, new LLMServiceActivity(
            LLMOpenAIModule.PROVIDER,
            ModelId.of(LLMOpenAIModule.VOCABULARY, model),
            profile.location(),
            modelUsage.tokens(),
            modelUsage.requests(),
            Money.NONE
        )));

        return Optional.of(new LLMActivityData(ActivityRegime.MEASURED, range, activities));
    }

    /* The report counts the cached part of the input in the input, and reasoning in the output, as TokenKind does */
    private static TokenUsage tokens(OpenAIUsageReport.Result result)
    {
        Map<TokenKind, Long> counts = new EnumMap<>(TokenKind.class);
        counts.put(INPUT, result.inputTokens());
        if (result.inputCachedTokens() != null)
            counts.put(CACHED_INPUT, result.inputCachedTokens());
        if (result.outputTokens() != null)
            counts.put(OUTPUT, result.outputTokens());
        return TokenUsage.of(counts);
    }

    private static List<String> nullIfEmpty(List<String> values)
    {
        return values.isEmpty() ? null : values;
    }

    private record ModelUsage(TokenUsage tokens, long requests)
    {
        private ModelUsage plus(ModelUsage other)
        {
            return new ModelUsage(this.tokens.plus(other.tokens), this.requests + other.requests);
        }
    }

    enum BucketWidth
    {
        HOUR("1h", 168, Duration.ofHours(1)),
        DAY("1d", 31, Duration.ofDays(1)),
        ;

        private final String code;
        private final int limit;
        private final Duration duration;

        BucketWidth(String code, int limit, Duration duration)
        {
            this.code = code;
            this.limit = limit;
            this.duration = duration;
        }

        static BucketWidth forResolution(Duration resolution)
        {
            return resolution.toMillis() % DAY.duration.toMillis() == 0 ? DAY : HOUR;
        }
    }
}
