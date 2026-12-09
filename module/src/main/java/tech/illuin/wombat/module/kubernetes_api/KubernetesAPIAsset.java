package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.configuration.NamespacesConfiguration;
import tech.illuin.wombat.core.asset.type.AssetType;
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
public record KubernetesAPIAsset(
    @JsonUnwrapped AssetIdentity identity,
    @NotNull @Valid @JsonPropertyDescription("How the cluster's API is reached: a kubeconfig held by a secret, or the ServiceAccount of Wombat's pod") KubernetesAPIAuth auth,
    @JsonPropertyDescription("Namespaces to poll, all namespaces when empty or omitted") Set<String> namespaces,
    @JsonPropertyDescription("Read timeout of the Kubernetes API requests (ISO-8601), the client's default when omitted") @JsonAlias("read-timeout") Optional<Duration> readTimeout,
    @JsonPropertyDescription("Polling interval, the monitor's default when omitted") Period period,
    @NotNull @Valid @JsonPropertyDescription("Server hardware profile, inferred from the cluster when omitted") KubernetesAPIServerProfile profile
) implements Asset, SecretAware, Monitorable
{
    public KubernetesAPIAsset
    {
        namespaces = namespaces != null ? Set.copyOf(namespaces) : Set.of();
        readTimeout = readTimeout != null ? readTimeout : Optional.empty();
        profile = profile != null ? profile : KubernetesAPIInferredProfile.DEFAULT;
    }

    /** An asset polled through a kubeconfig. */
    public KubernetesAPIAsset(
        AssetIdentity identity,
        SecretKey kubeconfigKey,
        Set<String> namespaces,
        Optional<String> context,
        Optional<Duration> readTimeout,
        Period period,
        KubernetesAPIServerProfile profile
    ) {
        this(identity, kubeconfigKey != null ? new KubernetesAPIKubeconfigAuth(kubeconfigKey, context) : null, namespaces, readTimeout, period, profile);
    }

    @Override
    public AssetType type()
    {
        return KubernetesAPIModule.TYPE;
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
        return switch (this.auth)
        {
            case KubernetesAPIKubeconfigAuth kubeconfig -> Set.of(kubeconfig.key().value());
            case KubernetesAPIServiceAccountAuth serviceAccount -> Set.of();
            case null -> throw new IllegalStateException("Asset " + this.identity.id() + " declares no auth");
        };
    }
}
