package tech.illuin.wombat.module.llm_openrouter;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.secret.SecretKey;

import java.util.Set;

/**
 * The module's own settings tell the OpenRouter API every asset calls, unless an asset sets its own; an asset's tell its
 * management key as well.
 */
@JsonClassDescription("OpenRouter organization or workspace whose traffic is read from its analytics, and the OpenRouter API it is read from")
public record LLMOpenRouterSettings(
    @JsonPropertyDescription("Base URL of the OpenRouter API, the module's when unset") String apiUrl,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port, the module's when unset") String proxyUrl,
    @NotNull @JsonPropertyDescription("Secret holding an OpenRouter management key, required on an asset; an inference key is rejected") SecretKey managementKey
) implements Settings, SecretAware
{
    public static final String DEFAULT_API_URL = "https://openrouter.ai/api";
    /** The public API, reached directly: what applies when the host gives the module no settings. */
    public static final LLMOpenRouterSettings DEFAULT = new LLMOpenRouterSettings(DEFAULT_API_URL, null, null);

    public LLMOpenRouterSettings(String apiUrl, String proxyUrl)
    {
        this(apiUrl, proxyUrl, null);
    }

    @Override
    public Set<String> requiredSecretKeys()
    {
        if (this.managementKey == null)
            throw new IllegalStateException("No managementKey is set");
        return Set.of(this.managementKey.value());
    }

    /**
     * @return these settings, with {@code module}'s API URL and proxy where they set none
     */
    public LLMOpenRouterSettings over(LLMOpenRouterSettings module)
    {
        return new LLMOpenRouterSettings(
            this.apiUrl == null || this.apiUrl.isBlank() ? module.apiUrl() : this.apiUrl,
            this.proxyUrl == null || this.proxyUrl.isBlank() ? module.proxyUrl() : this.proxyUrl,
            this.managementKey
        );
    }
}
