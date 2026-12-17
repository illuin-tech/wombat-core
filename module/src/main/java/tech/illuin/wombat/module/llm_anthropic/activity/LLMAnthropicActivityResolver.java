package tech.illuin.wombat.module.llm_anthropic.activity;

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
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicSettings;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicModule;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicProfile;
import tech.illuin.wombat.module.llm_anthropic.connector.AnthropicAdminClient;
import tech.illuin.wombat.module.llm_anthropic.connector.model.AnthropicUsageReport;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.module.Settings;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.ArrayList;
import java.util.List;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

public class LLMAnthropicActivityResolver implements WombatActivityResolver
{
    private final AnthropicAdminClient client;

    private static final Logger logger = LoggerFactory.getLogger(LLMAnthropicActivityResolver.class);

    public LLMAnthropicActivityResolver(AnthropicAdminClient client)
    {
        this.client = client;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof LLMAnthropicSettings;
    }

    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<AssetProfile> profile, Versioned<Settings> settings, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        List<ActivityData> activities = new ArrayList<>();
        for (Versioned.Version<LLMAnthropicProfile> version : profile.as(LLMAnthropicProfile.class).over(range).toList())
            this.resolve(identity, version.value(), version.range(), filter).ifPresent(activity -> activities.addAll(activity.activity()));
        return activities.isEmpty() ? Optional.empty() : Optional.of(new AssetActivity(identity, activities));
    }

    /**
     * Resolves the activity over {@code range}, over which the asset declared {@code profile}.
     */
    private Optional<AssetActivity> resolve(AssetIdentity identity, LLMAnthropicProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        Map<String, Map<Long, TokenUsage>> usage = fetch(this.client, profile, range.start(), range.end(), BucketWidth.forResolution(range.resolution()), identity.id());
        Set<String> filteredServiceIds = filter == null ? Set.of() : filter.filterServiceIds(identity);

        List<TimeRange> slots = range.split();
        long rangeStart = toEpochMs(range.start());
        long resolutionMs = range.resolution().toMillis();

        Map<Long, Map<String, TokenUsage>> tokensPerSlot = new HashMap<>();
        usage.forEach((model, perBucket) -> {
            if (!filteredServiceIds.isEmpty() && !filteredServiceIds.contains(model))
                return;
            perBucket.forEach((bucketStart, tokens) -> {
                long slotIndex = Math.clamp(Math.floorDiv(bucketStart - rangeStart, resolutionMs), 0, slots.size() - 1);
                tokensPerSlot.computeIfAbsent(rangeStart + slotIndex * resolutionMs, s -> new LinkedHashMap<>())
                    .merge(model, tokens, TokenUsage::plus);
            });
        });

        List<ActivityData> activities = slots.stream()
            .map(slot -> resolveSlot(profile, slot, tokensPerSlot))
            .flatMap(Optional::stream)
            .toList();

        return activities.isEmpty()
            ? Optional.empty()
            : Optional.of(new AssetActivity(identity, activities));
    }

    private static Optional<ActivityData> resolveSlot(LLMAnthropicProfile profile, TimeRange range, Map<Long, Map<String, TokenUsage>> tokensPerSlot)
    {
        Map<String, TokenUsage> tokensPerModel = tokensPerSlot.getOrDefault(toEpochMs(range.start()), Map.of());
        if (tokensPerModel.isEmpty())
            return Optional.empty();

        Map<String, LLMServiceActivity> activities = new LinkedHashMap<>();
        tokensPerModel.forEach((model, tokens) -> activities.put(model, new LLMServiceActivity(
            LLMAnthropicModule.PROVIDER,
            ModelId.of(LLMAnthropicModule.VOCABULARY, model),
            profile.location(),
            tokens,
            (double) tokens.by(OUTPUT).orElse(0L) / profile.outputTokensPerRequest(),
            Money.NONE
        )));

        return Optional.of(new LLMActivityData(ActivityRegime.MEASURED, range, activities));
    }

    private static Map<String, Map<Long, TokenUsage>> fetch(
        AnthropicAdminClient adminClient,
        LLMAnthropicProfile profile,
        Instant start,
        Instant end,
        BucketWidth width,
        String assetId
    ) throws WombatActivityException
    {
        logger.debug("Fetching Anthropic usage for asset {} over [{}, {}) with {} buckets", assetId, start, end, width.code);

        Map<String, Map<Long, TokenUsage>> usage = new TreeMap<>();
        String page = null;
        try {
            do {
                AnthropicUsageReport report = adminClient.usageReport(
                    start.toString(),
                    end.toString(),
                    width.code,
                    width.limit,
                    nullIfEmpty(profile.models()),
                    nullIfEmpty(profile.workspaceIds()),
                    nullIfEmpty(profile.apiKeyIds()),
                    page
                );
                if (report == null || report.data() == null)
                    break;

                for (AnthropicUsageReport.Bucket bucket : report.data())
                {
                    if (bucket.results() == null || bucket.results().isEmpty() || bucket.startingAt() == null)
                        continue;
                    long bucketStart = Instant.parse(bucket.startingAt()).toEpochMilli();
                    for (AnthropicUsageReport.Result result : bucket.results())
                    {
                        if (result.model() == null)
                            continue;
                        usage.computeIfAbsent(result.model(), m -> new TreeMap<>())
                            .merge(bucketStart, tokens(result), TokenUsage::plus);
                    }
                }
                page = report.hasMore() ? report.nextPage() : null;
            }
            while (page != null);
        }
        catch (FeignException | MissingSecretException e) {
            throw new WombatActivityException("Anthropic usage report failed for asset " + assetId + ": " + e.getMessage(), e);
        }
        return usage;
    }

    /* The report counts uncached, cache-read and cache-creation input apart, all three being prompt tokens */
    private static TokenUsage tokens(AnthropicUsageReport.Result result)
    {
        AnthropicUsageReport.CacheCreation creation = result.cacheCreation();
        long cacheCreationTokens = creation == null ? 0L : creation.ephemeral1hInputTokens() + creation.ephemeral5mInputTokens();
        return TokenUsage.of(INPUT, result.uncachedInputTokens() + cacheCreationTokens + result.cacheReadInputTokens())
            .with(CACHED_INPUT, result.cacheReadInputTokens())
            .with(OUTPUT, result.outputTokens());
    }

    private static List<String> nullIfEmpty(List<String> values)
    {
        return values.isEmpty() ? null : values;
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
