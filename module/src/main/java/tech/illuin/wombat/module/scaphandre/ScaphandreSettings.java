package tech.illuin.wombat.module.scaphandre;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Monitorable;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.module.service.prometheus.PrometheusEndpoint;

import java.util.Set;

@JsonClassDescription("Kubernetes cluster whose container CPU usage and electric power are polled from the Scaphandre metrics in Prometheus")
public record ScaphandreSettings(
    @NotBlank @JsonPropertyDescription("Base URL of the Prometheus server scraping Scaphandre and kube-state-metrics") String prometheusUrl,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl,
    @JsonPropertyDescription("Basic authentication username") String username,
    @JsonPropertyDescription("Secret holding the basic authentication password, required with a username") SecretKey passwordKey,
    @JsonPropertyDescription("Namespaces to poll, all namespaces when empty or omitted") Set<String> namespaces,
    @JsonPropertyDescription("Label matchers added to every series selector, e.g. cluster=\"prod\", to pick one cluster out of a shared Prometheus") String selector,
    @JsonProperty(defaultValue = "with_host_share") @JsonPropertyDescription("Power recorded for each container: as Scaphandre reports it, or with a share of the power it attributes to no process")
    PowerMode powerMode,
    @JsonPropertyDescription("Polling interval, the monitor's default when omitted") Period period
) implements Settings, SecretAware, Monitorable, PrometheusEndpoint
{
    public static final PowerMode DEFAULT_POWER_MODE = PowerMode.WITH_HOST_SHARE;

    public ScaphandreSettings
    {
        namespaces = namespaces != null ? Set.copyOf(namespaces) : Set.of();
        powerMode = powerMode != null ? powerMode : DEFAULT_POWER_MODE;
    }

    @Override
    public Set<String> requiredSecretKeys()
    {
        if (!this.usesBasicAuth())
            return Set.of();
        if (this.passwordKey == null)
            throw new IllegalStateException("A Prometheus username is set but no password-key");

        return Set.of(this.passwordKey.value());
    }

    public enum PowerMode
    {
        /**
         * The power Scaphandre attributes to the container: its node's power times the container's share of the node's CPU
         * capacity, i.e. the node's power over the container's CPU time.
         */
        @JsonProperty("reported")
        REPORTED,
        /**
         * Scaphandre's power plus a share of what it attributes to no container (the node's power while its CPU is idle,
         * the kernel, the processes outside containers), in proportion to the container's CPU usage among the node's
         * containers.
         */
        @JsonProperty("with_host_share")
        WITH_HOST_SHARE
    }
}
