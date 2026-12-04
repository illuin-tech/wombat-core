package tech.illuin.wombat.module.openmodels;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.module.ModuleSettings;

import java.util.Objects;

@JsonClassDescription("The OpenModels API instance the OpenModels module calls")
public record OpenModelsSettings(
    @NotBlank @JsonPropertyDescription("Base URI of the OpenModels API") String uri,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl
) implements ModuleSettings
{
    public static final String DEFAULT_URI = "https://api.openmodels.run/";
    /** The public API, reached directly: what applies when the host gives the module no settings. */
    public static final OpenModelsSettings DEFAULT = new OpenModelsSettings(DEFAULT_URI, null);

    public OpenModelsSettings
    {
        Objects.requireNonNull(uri, "uri cannot be null");
    }

    @Override
    public ModuleType type()
    {
        return OpenModelsModule.TYPE;
    }
}
