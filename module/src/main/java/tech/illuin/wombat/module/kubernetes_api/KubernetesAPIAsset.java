package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.PatchableAsset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.CloudServerProfile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Monitorable;
import tech.illuin.wombat.core.source.Period;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;

@JsonClassDescription("Kubernetes cluster whose container CPU usage is polled from its API")
@JsonDeserialize(builder = KubernetesAPIAsset.Reader.class)
public record KubernetesAPIAsset(
    @JsonUnwrapped AssetIdentity identity,
    @NotNull @Valid @JsonPropertyDescription("How the cluster's API is reached: a kubeconfig held by a secret, or the ServiceAccount of Wombat's pod") KubernetesAPIAuth auth,
    @JsonPropertyDescription("Namespaces to poll, all namespaces when empty or omitted") Set<String> namespaces,
    @JsonPropertyDescription("Read timeout of the Kubernetes API requests (ISO-8601), the client's default when omitted") Optional<Duration> readTimeout,
    @JsonPropertyDescription("Polling interval, the monitor's default when omitted") Period period,
    @NotNull @Valid @JsonPropertyDescription("Server hardware profile, inferred from the cluster when omitted") KubernetesAPIServerProfile profile
) implements PatchableAsset, SecretAware, Monitorable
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
     * Inferred profiles become the cloud or bare server profile they describe.
     */
    @Override
    public KubernetesAPIAsset withProfile(AssetProfile profile)
    {
        KubernetesAPIServerProfile serverProfile = switch (profile)
        {
            case KubernetesAPIServerProfile declared -> declared;
            case CloudServerProfile cloud -> new KubernetesAPICloudProfile(cloud.provider(), cloud.instanceType(), cloud.location(), cloud.lifespan());
            case BareServerProfile bare -> new KubernetesAPIBareServerProfile(bare.location(), bare.lifespan(), bare.cpu(), bare.ram(), bare.ssd(), bare.hdd(), bare.gpu());
            default -> throw new IllegalArgumentException("Asset-type " + this.type().name() + " cannot have a " + profile.getClass().getSimpleName() + " profile");
        };
        return new KubernetesAPIAsset(this.identity, this.auth, this.namespaces, this.readTimeout, this.period, serverProfile);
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

    /**
     * Reads an asset, also when written before {@code auth}: its kubeconfig key and context were then properties of the
     * asset itself, and become a kubeconfig auth, the only form written. A builder rather than a creator, so that its
     * properties keep implicit names, which the YAML naming strategy turns into kebab-case. They are not described by
     * the asset's schema, made of its record components.
     */
    @JsonPOJOBuilder(withPrefix = "")
    // Assets persisted with a kubeconfig path still load, but the path is never read: they need a kubeconfig auth
    @JsonIgnoreProperties({"configPath", "config-path"})
    static final class Reader
    {
        private AssetIdentity identity;
        private KubernetesAPIAuth auth;
        private SecretKey kubeconfigKey;
        private String context;
        private Set<String> namespaces;
        private Duration readTimeout;
        private Period period;
        private KubernetesAPIServerProfile profile;

        @JsonUnwrapped
        public Reader identity(AssetIdentity identity)
        {
            this.identity = identity;
            return this;
        }

        public Reader auth(KubernetesAPIAuth auth)
        {
            this.auth = auth;
            return this;
        }

        /** Legacy: a kubeconfig auth's key. The kebab-case alias reads assets persisted before 0.15, as for {@link #readTimeout}. */
        @JsonAlias("kubeconfig-key")
        public Reader kubeconfigKey(SecretKey kubeconfigKey)
        {
            this.kubeconfigKey = kubeconfigKey;
            return this;
        }

        /** Legacy: a kubeconfig auth's context. */
        public Reader context(String context)
        {
            this.context = context;
            return this;
        }

        public Reader namespaces(Set<String> namespaces)
        {
            this.namespaces = namespaces;
            return this;
        }

        // The kebab-case alias reads assets persisted before 0.15, when properties were named that way
        @JsonAlias("read-timeout")
        public Reader readTimeout(Duration readTimeout)
        {
            this.readTimeout = readTimeout;
            return this;
        }

        public Reader period(Period period)
        {
            this.period = period;
            return this;
        }

        public Reader profile(KubernetesAPIServerProfile profile)
        {
            this.profile = profile;
            return this;
        }

        public KubernetesAPIAsset build()
        {
            boolean legacy = this.kubeconfigKey != null || this.context != null;
            if (this.auth != null && legacy)
                throw new IllegalArgumentException("Asset " + (this.identity != null ? this.identity.id() : null) + " sets both auth and kubeconfig-key or context: move them into auth");

            KubernetesAPIAuth resolved = this.auth == null && this.kubeconfigKey != null
                ? new KubernetesAPIKubeconfigAuth(this.kubeconfigKey, Optional.ofNullable(this.context))
                : this.auth;
            return new KubernetesAPIAsset(this.identity, resolved, this.namespaces, Optional.ofNullable(this.readTimeout), this.period, this.profile);
        }
    }
}
