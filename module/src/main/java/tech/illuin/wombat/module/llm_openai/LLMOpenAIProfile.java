package tech.illuin.wombat.module.llm_openai;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.llm.LLMProfile;

import java.util.List;

@JsonClassDescription("Scope of the usage report")
public record LLMOpenAIProfile(
    @JsonProperty(defaultValue = "USA") @JsonPropertyDescription("Country where inference is assumed to occur") Country location,
    @JsonPropertyDescription("Model identifiers the usage report is restricted to, all models when empty") List<String> models,
    @JsonPropertyDescription("Project identifiers the usage report is restricted to, all projects when empty") List<String> projectIds,
    @JsonPropertyDescription("API key identifiers the usage report is restricted to, all API keys when empty") List<String> apiKeyIds
) implements LLMProfile
{
    public LLMOpenAIProfile
    {
        location = location == null ? Country.US : location;
        models = models == null ? List.of() : List.copyOf(models);
        projectIds = projectIds == null ? List.of() : List.copyOf(projectIds);
        apiKeyIds = apiKeyIds == null ? List.of() : List.copyOf(apiKeyIds);
    }
}
