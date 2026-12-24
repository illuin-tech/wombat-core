package tech.illuin.wombat.module.ovhcloud;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

@JsonClassDescription("The OVHcloud API the OVHcloud module lists the Public Cloud catalog of")
public record OVHCloudSettings(
    @NotBlank @JsonPropertyDescription("Base URI of the OVHcloud API, version included") String uri,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl
) implements Settings
{
    public static final String DEFAULT_URI = "https://api.ovh.com/1.0/";

    /** The public API, reached directly: what applies when the host gives the module no settings. */
    public static final OVHCloudSettings DEFAULT = new OVHCloudSettings(DEFAULT_URI, null);

    public OVHCloudSettings
    {
        Objects.requireNonNull(uri, "uri cannot be null");
    }
}
