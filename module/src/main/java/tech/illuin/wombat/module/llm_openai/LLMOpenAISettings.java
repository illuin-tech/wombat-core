package tech.illuin.wombat.module.llm_openai;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.secret.SecretKey;

import java.util.Set;

@JsonClassDescription("OpenAI organization whose usage is read from the Admin API usage report")
public record LLMOpenAISettings(
    @JsonProperty(defaultValue = LLMOpenAISettings.DEFAULT_API_URL) @JsonPropertyDescription("Base URL of the OpenAI API") String apiUrl,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl,
    @NotNull @JsonPropertyDescription("Secret holding an OpenAI Admin API key") SecretKey adminKey
) implements Settings, SecretAware
{
    public static final String DEFAULT_API_URL = "https://api.openai.com";

    @Override
    public Set<String> requiredSecretKeys()
    {
        if (this.adminKey == null)
            throw new IllegalStateException("No adminKey is set");

        return Set.of(this.adminKey.value());
    }

    public String resolvedApiUrl()
    {
        return this.apiUrl == null || this.apiUrl.isBlank() ? DEFAULT_API_URL : this.apiUrl;
    }
}
