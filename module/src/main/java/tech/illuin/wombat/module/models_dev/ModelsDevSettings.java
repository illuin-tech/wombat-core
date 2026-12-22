package tech.illuin.wombat.module.models_dev;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

@JsonClassDescription("The models.dev catalog the models.dev module lists")
public record ModelsDevSettings(
    @NotBlank @JsonPropertyDescription("Base URI of the models.dev catalog") String uri,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl
) implements Settings
{
    public static final String DEFAULT_URI = "https://models.dev/";
    /** The public catalog, reached directly: what applies when the host gives the module no settings. */
    public static final ModelsDevSettings DEFAULT = new ModelsDevSettings(DEFAULT_URI, null);

    public ModelsDevSettings
    {
        Objects.requireNonNull(uri, "uri cannot be null");
    }
}
