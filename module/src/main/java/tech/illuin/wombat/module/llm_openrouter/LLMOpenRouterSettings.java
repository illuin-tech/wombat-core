package tech.illuin.wombat.module.llm_openrouter;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.module.ModuleSettings;

import java.util.Objects;

@JsonClassDescription("The OpenRouter API the OpenRouter modules call, unless an asset sets its own")
public record LLMOpenRouterSettings(
    @NotBlank @JsonPropertyDescription("Base URL of the OpenRouter API") String apiUrl,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl
) implements ModuleSettings
{
    public static final String DEFAULT_API_URL = "https://openrouter.ai/api";
    /** The public API, reached directly: what applies when the host gives the module no settings. */
    public static final LLMOpenRouterSettings DEFAULT = new LLMOpenRouterSettings(DEFAULT_API_URL, null);

    public LLMOpenRouterSettings
    {
        Objects.requireNonNull(apiUrl, "apiUrl cannot be null");
    }

    @Override
    public ModuleType type()
    {
        return LLMOpenRouterModule.TYPE;
    }
}
