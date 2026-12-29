package tech.illuin.wombat.module.boavizta;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.module.Settings;

import java.util.Objects;

@JsonClassDescription("The BoaviztAPI instance the Boavizta module calls")
public record BoaviztaSettings(
    @NotBlank @JsonPropertyDescription("Base URI of the BoaviztAPI, version included") String uri,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl,
    @JsonPropertyDescription("Location assumed for the assets located in the world (XXX), e.g. EEE for Europe; the world average when omitted") Country defaultLocation
) implements Settings
{
    public static final String DEFAULT_URI = "https://api.boavizta.org/v1/";
    /** The public API, reached directly: what applies when the host gives the module no settings. */
    public static final BoaviztaSettings DEFAULT = new BoaviztaSettings(DEFAULT_URI, null, Country.WORLD);

    public BoaviztaSettings
    {
        Objects.requireNonNull(uri, "uri cannot be null");
        if (defaultLocation == null)
            defaultLocation = Country.WORLD;
    }

    /**
     * Settings assuming no location: assets located in the world get the world average.
     */
    public BoaviztaSettings(String uri, String proxyUrl)
    {
        this(uri, proxyUrl, Country.WORLD);
    }
}
