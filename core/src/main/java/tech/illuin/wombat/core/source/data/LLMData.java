package tech.illuin.wombat.core.source.data;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.util.Objects;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;

/**
 * @param tokens the tokens the service handled over the sampled window, by the kinds its source measures
 * @param spend  what the service cost over the sampled window, as its source reports it; {@link Money#NONE} when it
 *               reports none, which a free service is not: it costs 0
 */
@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.PROPERTY,
    property = "family",
    defaultImpl = LLMData.class
)
public record LLMData(
    String serviceId,
    ModelProviderId provider,
    ModelId model,
    Country location,
    TokenUsage tokens,
    long requests,
    @JsonInclude(NON_EMPTY) Money spend
) implements MetricData {
    public LLMData {
        serviceId = Objects.requireNonNull(serviceId);
        provider = Objects.requireNonNull(provider);
        model = Objects.requireNonNull(model);
        location = Objects.requireNonNull(location);
        tokens = tokens != null ? tokens : TokenUsage.NONE;
        spend = spend != null ? spend : Money.NONE;
    }

    @Override
    public ServiceFamily serviceFamily()
    {
        return ServiceFamily.LLM;
    }
}
