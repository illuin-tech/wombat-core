package tech.illuin.wombat.module.llm_openrouter;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.llm.LLMProfile;
import tech.illuin.wombat.core.asset.term.ModelId;

import java.util.List;

@JsonClassDescription("Scope of the analytics read from OpenRouter")
public record LLMOpenRouterProfile(
    @JsonProperty(defaultValue = "USA") @JsonPropertyDescription("Country where inference is assumed to occur") Country location,
    @JsonPropertyDescription("Models the analytics are restricted to, resolved into OpenRouter's permaslugs (e.g. openrouter:anthropic/claude-4.5-sonnet-20250929), all models when empty") List<ModelId> models,
    @JsonPropertyDescription("Workspace identifiers the analytics are restricted to, includes all workspaces when empty") List<String> workspaceIds,
    @JsonPropertyDescription("API key identifiers the analytics are restricted to, includes all API keys when empty") List<String> apiKeyIds
) implements LLMProfile
{
    public LLMOpenRouterProfile
    {
        location = location == null ? Country.US : location;
        models = models == null ? List.of() : List.copyOf(models);
        workspaceIds = workspaceIds == null ? List.of() : List.copyOf(workspaceIds);
        apiKeyIds = apiKeyIds == null ? List.of() : List.copyOf(apiKeyIds);
    }
}
