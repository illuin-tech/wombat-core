package tech.illuin.wombat.module.ecologits;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

@JsonClassDescription("The Ecologits API instance the Ecologits module calls")
public record EcologitsSettings(
    @NotBlank @JsonPropertyDescription("Base URI of the Ecologits API") String uri,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl,
    @JsonPropertyDescription("Location assumed for the assets located in the world (XXX), e.g. EEE for Europe; the world average when omitted") Country defaultLocation
) implements Settings
{
    public static final String DEFAULT_URI = "https://api.ecologits.ai/";
    /** The public API, reached directly: what applies when the host gives the module no settings. */
    public static final EcologitsSettings DEFAULT = new EcologitsSettings(DEFAULT_URI, null, Country.WORLD);

    public EcologitsSettings
    {
        Objects.requireNonNull(uri, "uri cannot be null");
        if (defaultLocation == null)
            defaultLocation = Country.WORLD;
    }

    /**
     * Settings assuming no location: assets located in the world get the world average.
     */
    public EcologitsSettings(String uri, String proxyUrl)
    {
        this(uri, proxyUrl, Country.WORLD);
    }
}
