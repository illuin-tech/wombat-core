package tech.illuin.wombat.module.llm_static;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.llm.LLMProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.module.llm_static.scenario.Scenario;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonClassDescription("Models and their modeled traffic")
public record LLMStaticProfile(
    @JsonProperty(defaultValue = "UTC") @JsonPropertyDescription("Time zone the scenarios' times are evaluated in, e.g. Europe/Paris") ZoneId zoneId,
    @NotNull @NotEmpty @JsonPropertyDescription("Models and their scenarios") List<@Valid ModelConfig> models
) implements LLMProfile
{
    public LLMStaticProfile
    {
        zoneId = zoneId != null ? zoneId : ZoneOffset.UTC;
        models = models != null ? List.copyOf(models) : List.of();
    }

    public LLMStaticProfile(List<ModelConfig> models)
    {
        this(ZoneOffset.UTC, models);
    }

    public LLMStaticProfile(ModelProviderId provider, ModelId model, Country location, long requestPerYear, int outputTokenPerRequest, List<Scenario> scenarios)
    {
        this(ZoneOffset.UTC, List.of(new ModelConfig(provider, model, location, requestPerYear, outputTokenPerRequest, scenarios)));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonClassDescription("Model, its traffic volume and the scenarios that shape it")
    public record ModelConfig(
        @NotNull @JsonPropertyDescription("Foundation model provider") ModelProviderId provider,
        @NotNull @JsonPropertyDescription("Model identifier, as listed by Ecologits") ModelId model,
        @NotNull @JsonPropertyDescription("Country where inference is assumed to occur") Country location,
        @NotNull @PositiveOrZero @JsonPropertyDescription("Requests in a 365-day year, spread along the scenarios' shape") Long requestPerYear,
        @NotNull @PositiveOrZero @JsonPropertyDescription("Mean output tokens of a request") Integer outputTokenPerRequest,
        @PositiveOrZero @JsonPropertyDescription("Mean prompt tokens of a request, read from a cache or not, left unmodeled when omitted") Integer inputTokenPerRequest,
        @PositiveOrZero @JsonPropertyDescription("Mean cached prompt tokens of a request, part of inputTokenPerRequest, left unmodeled when omitted") Integer cachedInputTokenPerRequest,
        @NotNull @NotEmpty @JsonPropertyDescription("Traffic scenarios, the busiest applicable one drawing the shape at each instant") List<@Valid Scenario> scenarios
    ) {
        public ModelConfig
        {
            scenarios = scenarios != null ? List.copyOf(scenarios) : List.of();
        }

        /**
         * A model whose prompts are left unmodeled.
         */
        public ModelConfig(ModelProviderId provider, ModelId model, Country location, Long requestPerYear, Integer outputTokenPerRequest, List<Scenario> scenarios)
        {
            this(provider, model, location, requestPerYear, outputTokenPerRequest, null, null, scenarios);
        }
    }
}
