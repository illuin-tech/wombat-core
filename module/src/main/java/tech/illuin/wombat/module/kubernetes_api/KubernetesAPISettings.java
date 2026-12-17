package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Monitorable;
import tech.illuin.wombat.core.source.Period;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;

@JsonClassDescription("Kubernetes cluster whose container CPU usage is polled from its API")
// Assets persisted with a kubeconfig path still load, but the path is never read: they need an auth
@JsonIgnoreProperties({"configPath", "config-path"})
public record KubernetesAPISettings(
    @NotNull @Valid @JsonPropertyDescription("How the cluster's API is reached: a kubeconfig held by a secret, or the ServiceAccount of Wombat's pod") KubernetesAPIAuth auth,
    @JsonPropertyDescription("Namespaces to poll, all namespaces when empty or omitted") Set<String> namespaces,
    @JsonPropertyDescription("Read timeout of the Kubernetes API requests (ISO-8601), the client's default when omitted") @JsonAlias("read-timeout") Optional<Duration> readTimeout,
    @JsonPropertyDescription("Polling interval, the monitor's default when omitted") Period period
) implements Settings, SecretAware, Monitorable
{
    public KubernetesAPISettings
    {
        namespaces = namespaces != null ? Set.copyOf(namespaces) : Set.of();
        readTimeout = readTimeout != null ? readTimeout : Optional.empty();
    }

    /** The settings of a cluster polled through a kubeconfig. */
    public KubernetesAPISettings(
        SecretKey kubeconfigKey,
        Set<String> namespaces,
        Optional<String> context,
        Optional<Duration> readTimeout,
        Period period
    ) {
        this(kubeconfigKey != null ? new KubernetesAPIKubeconfigAuth(kubeconfigKey, context) : null, namespaces, readTimeout, period);
    }

    @Override
    public Set<String> requiredSecretKeys()
    {
        return switch (this.auth)
        {
            case KubernetesAPIKubeconfigAuth kubeconfig -> Set.of(kubeconfig.key().value());
            case KubernetesAPIServiceAccountAuth serviceAccount -> Set.of();
            case null -> throw new IllegalStateException("No auth is set");
        };
    }
}
