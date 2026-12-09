package tech.illuin.wombat.module.kepler;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.configuration.NamespacesConfiguration;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Monitorable;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.module.service.prometheus.PrometheusEndpoint;

import java.util.Set;

@JsonClassDescription("Kubernetes cluster whose container CPU usage and electric power are polled from the Kepler metrics in Prometheus")
public record KeplerAsset(
    @JsonUnwrapped AssetIdentity identity,
    @NotBlank @JsonPropertyDescription("Base URL of the Prometheus server scraping Kepler") String prometheusUrl,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl,
    @JsonPropertyDescription("Basic authentication username") String username,
    @JsonPropertyDescription("Secret holding the basic authentication password, required with a username") SecretKey passwordKey,
    @JsonPropertyDescription("Namespaces to poll, all namespaces when empty or omitted") Set<String> namespaces,
    @JsonPropertyDescription("Label matchers added to every series selector, e.g. cluster=\"prod\", to pick one cluster out of a shared Prometheus") String selector,
    @JsonPropertyDescription("RAPL zones to read, which must not overlap: package and dram, or psys alone where the nodes expose it; package and dram when empty or omitted")
    Set<@Pattern(regexp = "package|core|uncore|dram|psys") String> zones,
    @JsonProperty(defaultValue = "reported") @JsonPropertyDescription("Power recorded for each container: as Kepler reports it, or with a share of its node's idle power")
    PowerMode powerMode,
    @JsonPropertyDescription("Polling interval, the monitor's default when omitted") Period period,
    @NotNull @Valid @JsonPropertyDescription("Server hardware profile of the nodes, inferred when omitted") KeplerServerProfile profile
) implements Asset, SecretAware, Monitorable, PrometheusEndpoint
{
    public static final Set<String> DEFAULT_ZONES = Set.of("package", "dram");
    public static final PowerMode DEFAULT_POWER_MODE = PowerMode.REPORTED;

    public KeplerAsset
    {
        namespaces = namespaces != null ? Set.copyOf(namespaces) : Set.of();
        zones = zones != null && !zones.isEmpty() ? Set.copyOf(zones) : DEFAULT_ZONES;
        /* Zones of the same reading would count the same watts twice */
        if (zones.contains("psys") && zones.size() > 1)
            throw new IllegalArgumentException("zones cannot list psys with other zones, psys holding the whole platform: " + zones);
        if (zones.contains("package") && (zones.contains("core") || zones.contains("uncore")))
            throw new IllegalArgumentException("zones cannot list package with core or uncore, which are parts of it: " + zones);
        powerMode = powerMode != null ? powerMode : DEFAULT_POWER_MODE;
        profile = profile != null ? profile : KeplerInferredProfile.DEFAULT;
    }

    @Override
    public AssetType type()
    {
        return KeplerModule.TYPE;
    }

    /**
     * The namespaces its profile is inferred from, which change the inferred hardware: a change of them gives the asset
     * a new version.
     */
    @Override
    public NamespacesConfiguration configuration()
    {
        return new NamespacesConfiguration(this.namespaces);
    }

    @Override
    public Set<String> requiredSecretKeys()
    {
        if (!this.usesBasicAuth())
            return Set.of();
        if (this.passwordKey == null)
            throw new IllegalStateException("Asset " + this.identity.id() + " declares a Prometheus username but no password-key");

        return Set.of(this.passwordKey.value());
    }

    public enum PowerMode
    {
        /** The power Kepler attributes to the container: its share of its node's active power, by CPU time. */
        @JsonProperty("reported")
        REPORTED,
        /**
         * Kepler's power plus a share of its node's idle power, which Kepler attributes to no one, in proportion to the
         * container's CPU usage among the node's containers.
         */
        @JsonProperty("with_idle_share")
        WITH_IDLE_SHARE
    }
}
