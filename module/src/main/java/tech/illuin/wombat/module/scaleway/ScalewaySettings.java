package tech.illuin.wombat.module.scaleway;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

@JsonClassDescription("The Scaleway API the Scaleway module lists the product catalog of")
public record ScalewaySettings(
    @NotBlank @JsonPropertyDescription("Base URI of the Scaleway API") String uri,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl
) implements Settings
{
    public static final String DEFAULT_URI = "https://api.scaleway.com/";

    /** The public API, reached directly: what applies when the host gives the module no settings. */
    public static final ScalewaySettings DEFAULT = new ScalewaySettings(DEFAULT_URI, null);

    public ScalewaySettings
    {
        Objects.requireNonNull(uri, "uri cannot be null");
    }
}
