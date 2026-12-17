package tech.illuin.wombat.module.llm_vertexai.activity;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.*;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenKind;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAISettings;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIProfile;
import tech.illuin.wombat.module.llm_vertexai.connector.GoogleClient;
import tech.illuin.wombat.module.llm_vertexai.connector.GoogleRegion;
import tech.illuin.wombat.module.llm_vertexai.connector.model.GoogleQueryResponse;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.module.Settings;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import java.util.ArrayList;
import java.util.List;

import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

public class LLMVertexAIActivityResolver implements WombatActivityResolver
{
    private final GoogleClient client;

    private static final Logger logger = LoggerFactory.getLogger(LLMVertexAIActivityResolver.class);

    public LLMVertexAIActivityResolver(GoogleClient client)
    {
        this.client = client;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof LLMVertexAISettings;
    }

    /**
     * Queries the usage once per scope and models the asset had over {@code range}, over the slots they applied to.
     */
    @Override
    public Optional<AssetActivity> resolve(AssetIdentity identity, Versioned<AssetProfile> profile, Versioned<Settings> settings, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        requireBounded(identity, range);
        Versioned<LLMVertexAIProfile> profiles = profile.as(LLMVertexAIProfile.class);
        List<ActivityData> activities = new ArrayList<>();
        for (Versioned.Version<LLMVertexAISettings> scope : settings.as(LLMVertexAISettings.class).over(range).toList())
        {
            for (Versioned.Version<LLMVertexAIProfile> version : profiles.over(scope.range()).toList())
                this.resolve(identity, version.value(), scope.value().resourceName(), version.range(), filter).ifPresent(activity -> activities.addAll(activity.activity()));
        }
        return activities.isEmpty() ? Optional.empty() : Optional.of(new AssetActivity(identity, activities));
    }

    private Optional<AssetActivity> resolve(AssetIdentity identity, LLMVertexAIProfile profile, String resourceName, TimeRange range, AssetFilter filter) throws WombatActivityException
    {

        Set<String> filteredServiceIds = filter == null ? Set.of() : filter.filterServiceIds(identity);
        Set<String> models = new HashSet<>(profile.models());
        if (!filteredServiceIds.isEmpty())
        {
            if (models.isEmpty())
                models.addAll(filteredServiceIds);
            else
                models.retainAll(filteredServiceIds);
            if (models.isEmpty())
                return Optional.empty();
        }

        List<TimeRange> slots = range.split();
        if (slots.isEmpty())
            return Optional.empty();

        Map<String, ModelUsage> usage = this.usage(identity, resourceName, range, models);

        List<ActivityData> activities = slots.stream()
            .map(slot -> activity(profile, slot, usage, models))
            .flatMap(Optional::stream)
            .toList();

        return activities.isEmpty() ? Optional.empty() : Optional.of(new AssetActivity(identity, activities));
    }

    private static void requireBounded(AssetIdentity identity, TimeRange range) throws WombatActivityException
    {
        if (range.start().equals(Instant.MIN) || range.end().equals(Instant.MAX))
            throw new WombatActivityException("Google usage cannot be queried over an unbounded range for asset " + identity.id());
    }

    private Map<String, ModelUsage> usage(AssetIdentity identity, String resourceName, TimeRange range, Set<String> models) throws WombatActivityException
    {
        String assetId = identity.id();
        String filter = buildFilter(models);
        String period = range.resolution().toSeconds() + "s";

        logger.debug("Fetching Google usage for asset {} over [{}, {}] aligned on {} with filter '{}'", assetId, range.start(), range.end(), period, filter);

        Map<String, ModelUsage> usage = new TreeMap<>();
        String pageToken = null;
        try {
            do {
                GoogleQueryResponse response = this.client.query(
                    resourceName,
                    filter,
                    range.start().toString(),
                    range.end().toString(),
                    period,
                    pageToken
                );
                if (response == null)
                    break;

                if (response.timeSeries() != null)
                    extractTimeSeriesPoints(assetId, models, response.timeSeries(), usage);

                pageToken = response.nextPageToken();
            }
            while (pageToken != null && !pageToken.isBlank());
        }
        /* IllegalStateException is how the auth interceptor reports a credential it cannot use. */
        catch (FeignException | IllegalStateException e) {
            throw new WombatActivityException("Google usage query failed for asset " + assetId + ": " + e.getMessage(), e);
        }
        return usage;
    }

    private static String buildFilter(Set<String> models)
    {
        String filter = "metric.type=\"aiplatform.googleapis.com/publisher/online_serving/token_count\" AND (metric.labels.type=\"input\" OR metric.labels.type=\"output\")";
        if (!models.isEmpty())
        {
            filter += " AND (" + models.stream().sorted()
                .map(model -> "resource.labels.model_user_id=\"" + model.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .collect(Collectors.joining(" OR ")) + ")";
        }
        return filter;
    }

    private static void extractTimeSeriesPoints(
        String assetId,
        Set<String> models,
        List<GoogleQueryResponse.TimeSeries> timeSeriesList,
        Map<String, ModelUsage> usage
    ) throws WombatActivityException
    {
        for (GoogleQueryResponse.TimeSeries series : timeSeriesList)
        {
            if (series.points() == null)
                continue;
            if (series.resource() == null || series.resource().labels() == null || series.resource().labels().model() == null || series.resource().labels().model().isBlank())
                throw new WombatActivityException("Google usage response has no model label for asset " + assetId);

            String model = series.resource().labels().model();
            if (!models.isEmpty() && !models.contains(model))
                continue;
            Optional<TokenKind> kind = kind(series);
            if (kind.isEmpty())
                continue;

            Country location = GoogleRegion.fromIdentifier(series.resource().labels().location())
                .map(GoogleRegion::country)
                .orElse(Country.WORLD);

            TreeMap<Instant, Long> points = usage.computeIfAbsent(model, key -> new ModelUsage(location, new EnumMap<>(TokenKind.class))).points()
                .computeIfAbsent(kind.get(), key -> new TreeMap<>());
            for (GoogleQueryResponse.Point point : series.points())
            {
                Optional<Instant> pointEnd = point.endTime();
                if (pointEnd.isEmpty())
                    continue;
                points.merge(pointEnd.get(), Math.max(0L, Math.round(point.numericValue())), Long::sum);
            }
        }
    }

    /* The metric's type label tells input tokens from output ones */
    private static Optional<TokenKind> kind(GoogleQueryResponse.TimeSeries series)
    {
        String type = series.metric() == null || series.metric().labels() == null ? null : series.metric().labels().type();
        return switch (type == null ? "" : type)
        {
            case "input" -> Optional.of(INPUT);
            case "output" -> Optional.of(OUTPUT);
            default -> Optional.empty();
        };
    }

    private static long tokensIn(ModelUsage modelUsage, TokenKind kind, TimeRange slot)
    {
        if (modelUsage == null || !modelUsage.points().containsKey(kind))
            return 0L;
        return modelUsage.points().get(kind).subMap(slot.start(), false, slot.end(), true).values().stream()
            .mapToLong(Long::longValue)
            .sum();
    }

    private static Optional<ActivityData> activity(LLMVertexAIProfile profile, TimeRange slot, Map<String, ModelUsage> usage, Set<String> models)
    {
        Map<String, LLMServiceActivity> services = new LinkedHashMap<>();
        Set<String> resolvedModels = models.isEmpty() ? usage.keySet() : models;
        resolvedModels.stream().sorted().forEach(model -> {
            ModelUsage modelUsage = usage.get(model);
            Country location = modelUsage == null ? Country.WORLD : modelUsage.location();
            long outputTokens = tokensIn(modelUsage, OUTPUT, slot);
            TokenUsage tokens = TokenUsage.of(INPUT, tokensIn(modelUsage, INPUT, slot)).with(OUTPUT, outputTokens);
            services.put(model, new LLMServiceActivity(
                LLMVertexAIModule.PROVIDER,
                ModelId.of(LLMVertexAIModule.VOCABULARY, model),
                location,
                tokens,
                (double) outputTokens / profile.outputTokensPerRequest(),
                Money.NONE
            ));
        });
        return services.isEmpty()
            ? Optional.empty()
            : Optional.of(new LLMActivityData(LLMVertexAIModule.TYPE.regime(), slot, services))
        ;
    }

    private record ModelUsage(Country location, Map<TokenKind, TreeMap<Instant, Long>> points) {}
}
