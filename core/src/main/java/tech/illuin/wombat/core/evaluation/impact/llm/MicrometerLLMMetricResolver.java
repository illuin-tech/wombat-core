package tech.illuin.wombat.core.evaluation.impact.llm;

import io.micrometer.core.instrument.MeterRegistry;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenKind;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.persistence.micrometer.data.Aggregation;
import tech.illuin.wombat.core.source.persistence.micrometer.data.MetricGroup;
import tech.illuin.wombat.core.source.persistence.micrometer.data.TagGroup;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

public class MicrometerLLMMetricResolver implements LLMMetricResolver
{
    private final MeterRegistry registry;

    private static final Map<String, Aggregation> VALUES = Map.of(METRIC_LLM_REQUEST_COUNT, Aggregation.SUM);

    private static final Set<String> TAGS = Set.of(
        TAG_ENVIRONMENT, TAG_ASSET, TAG_ASSET_TYPE,
        TAG_SERVICE, TAG_LLM_PROVIDER, TAG_LLM_MODEL, TAG_LLM_LOCATION
    );
    private static final Map<String, Aggregation> TOKEN_VALUES = Map.of(METRIC_LLM_TOKENS, Aggregation.SUM);
    /* A service's token counts are told apart by their kind */
    private static final Set<String> TOKEN_TAGS = Stream.concat(TAGS.stream(), Stream.of(TAG_LLM_TOKEN_KIND))
        .collect(Collectors.toUnmodifiableSet());
    private static final Map<String, Aggregation> SPEND_VALUES = Map.of(METRIC_LLM_SPEND, Aggregation.SUM);
    /* A service's spend is told apart by its currency */
    private static final Set<String> SPEND_TAGS = Stream.concat(TAGS.stream(), Stream.of(TAG_CURRENCY))
        .collect(Collectors.toUnmodifiableSet());

    public MicrometerLLMMetricResolver(MeterRegistry registry)
    {
        this.registry = registry;
    }

    @Override
    public Map<Long, Map<String, LLMServiceActivity>> serviceActivitiesPerBucket(TimeRange range, String assetId)
    {
        Map<String, LLMServiceActivity> activities = serviceActivities(assetId);
        return activities.isEmpty() ? Map.of() : perSlot(range, activities);
    }

    private Map<String, LLMServiceActivity> serviceActivities(String assetId)
    {
        Map<String, LLMServiceActivity> activities = new LinkedHashMap<>();

        for (MetricGroup group : this.gatherGroups(assetId, TAGS, VALUES))
            merge(activities, group, TokenUsage.NONE, group.value(METRIC_LLM_REQUEST_COUNT).orElse(0.0), Money.NONE);

        for (MetricGroup group : this.gatherGroups(assetId, TOKEN_TAGS, TOKEN_VALUES))
        {
            Optional<Double> count = group.value(METRIC_LLM_TOKENS);
            if (count.isEmpty())
                continue;
            TokenKind kind = TokenKind.valueOf(group.tag(TAG_LLM_TOKEN_KIND).orElseThrow());
            merge(activities, group, TokenUsage.of(kind, count.get().longValue()), 0.0, Money.NONE);
        }
        for (MetricGroup group : this.gatherGroups(assetId, SPEND_TAGS, SPEND_VALUES))
        {
            Optional<Double> amount = group.value(METRIC_LLM_SPEND);
            if (amount.isEmpty())
                continue;
            Currency currency = Currency.getInstance(group.tag(TAG_CURRENCY).orElseThrow());
            merge(activities, group, TokenUsage.NONE, 0.0, Money.of(amount.get(), currency));
        }
        return activities;
    }

    private static void merge(Map<String, LLMServiceActivity> activities, MetricGroup group, TokenUsage tokens, double requests, Money spend)
    {
        String serviceId = group.tag(TAG_SERVICE).orElse(null);
        if (serviceId == null)
            return;

        ModelProviderId provider = group.tag(TAG_LLM_PROVIDER).map(ModelProviderId::of).orElse(null);
        ModelId model = group.tag(TAG_LLM_MODEL).map(ModelId::of).orElse(null);
        Country location = group.tag(TAG_LLM_LOCATION).flatMap(Country::ofCode).orElse(null);

        activities.merge(serviceId, new LLMServiceActivity(provider, model, location, tokens, requests, spend),
            (oldVal, newVal) -> new LLMServiceActivity(
                newVal.provider() != null ? newVal.provider() : oldVal.provider(),
                newVal.model() != null ? newVal.model() : oldVal.model(),
                newVal.location() != null ? newVal.location() : oldVal.location(),
                oldVal.tokens().plus(newVal.tokens()),
                oldVal.requestCount() + newVal.requestCount(),
                oldVal.spend().plus(newVal.spend())
            )
        );
    }

    private List<MetricGroup> gatherGroups(String assetId, Set<String> tags, Map<String, Aggregation> values)
    {
        Map<TagGroup, MetricGroup> groups = new HashMap<>();
        for (var meter : this.registry.getMeters())
        {
            TagGroup.from(meter.getId(), tags)
                .filter(tg -> assetId == null || assetId.equals(tg.get(TAG_ASSET)))
                .map(tg -> groups.computeIfAbsent(tg, MetricGroup::new))
                .ifPresent(mg -> mg.recordValues(meter, values));
        }
        return new ArrayList<>(groups.values());
    }

    private static <V> Map<Long, V> perSlot(TimeRange range, V value)
    {
        Map<Long, V> perSlot = new LinkedHashMap<>();
        range.split().forEach(slot -> perSlot.put(toEpochMs(slot.start()), value));
        return perSlot;
    }
}
