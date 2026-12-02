package tech.illuin.wombat.module.llm_openrouter;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.secret.SecretKey;

import java.util.Set;

@JsonClassDescription("OpenRouter organization or workspace whose traffic is read from its analytics")
public record LLMOpenRouterAsset(
    @JsonUnwrapped AssetIdentity identity,
    @JsonPropertyDescription("Base URL of the OpenRouter API, the module's settings when unset") String apiUrl,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port, the module's settings when unset") String proxyUrl,
    @NotNull @JsonPropertyDescription("Secret holding an OpenRouter management key; an inference key is rejected") SecretKey managementKey,
    @NotNull @Valid @JsonPropertyDescription("Analytics scope") LLMOpenRouterProfile profile
) implements Asset, SecretAware
{
    @Override
    public AssetType type()
    {
        return LLMOpenRouterModule.TYPE;
    }

    @Override
    public Set<String> requiredSecretKeys()
    {
        if (this.managementKey == null)
            throw new IllegalStateException("Asset " + this.identity.id() + " declares no managementKey");

        return Set.of(this.managementKey.value());
    }

    /**
     * @return the module's settings, with this asset's API URL and proxy over them when it sets them
     */
    public LLMOpenRouterSettings resolvedSettings(LLMOpenRouterSettings settings)
    {
        return new LLMOpenRouterSettings(
            this.apiUrl == null || this.apiUrl.isBlank() ? settings.apiUrl() : this.apiUrl,
            this.proxyUrl == null || this.proxyUrl.isBlank() ? settings.proxyUrl() : this.proxyUrl
        );
    }
}
