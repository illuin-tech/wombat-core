package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.profile.ServerProfile;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * Infers the server profile of a Kubernetes asset declaring an {@link InferableServerProfile}, and keeps it for
 * {@code ttl} so that evaluations do not each query the cluster. A failed inference is not kept, and is attempted
 * again on the next evaluation.
 */
public final class KubernetesProfileResolver implements WombatProfileResolver, AutoCloseable
{
    public static final Duration DEFAULT_TTL = Duration.ofHours(1);

    private final ClusterInventory inventory;
    private final KubernetesProfileInference inference;
    private final Duration ttl;
    private final Clock clock;
    private Inferred inferred;

    public KubernetesProfileResolver(ClusterInventory inventory)
    {
        this(inventory, new KubernetesProfileInference(), DEFAULT_TTL, Clock.systemUTC());
    }

    public KubernetesProfileResolver(ClusterInventory inventory, KubernetesProfileInference inference, Duration ttl, Clock clock)
    {
        this.inventory = inventory;
        this.inference = inference;
        this.ttl = ttl;
        this.clock = clock;
    }

    /**
     * Serves every asset of its module, whatever profile it declares now: a version of the asset may have declared one
     * left to infer, which is inferred as the cluster is now. A declared profile is returned as is.
     */
    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof KubernetesAPISettings;
    }

    /**
     * @return the inferred profile of an asset declaring an {@link InferableServerProfile}, the declared profile of an
     * asset edited to declare one and not refreshed yet
     */
    @Override
    public AssetProfile resolve(AssetIdentity identity, AssetProfile declared, Settings settings) throws ProfileInferenceException
    {
        return this.infer(declared, (KubernetesAPISettings) settings);
    }

    /**
     * Infers the profile the cluster has now, within the namespaces of {@code settings}: what it inferred before is a
     * host's history.
     */
    private synchronized AssetProfile infer(AssetProfile declared, KubernetesAPISettings settings) throws ProfileInferenceException
    {
        if (!(declared instanceof InferableServerProfile hints))
            return declared;

        Set<String> polled = settings.namespaces();
        Instant now = this.clock.instant();

        if (this.inferred != null && this.inferred.matches(hints, polled) && now.isBefore(this.inferred.expiry()))
            return this.inferred.profile();

        ServerProfile profile = this.inference.infer(this.inventory, polled, hints);
        this.inferred = new Inferred(hints, polled, profile, now.plus(this.ttl));
        return profile;
    }

    @Override
    public void close()
    {
        this.inventory.close();
    }

    /* Keyed by the hints and namespaces the inference was made for, which an asset update may change. */
    private record Inferred(
        InferableServerProfile hints,
        Set<String> namespaces,
        ServerProfile profile,
        Instant expiry
    ) {
        boolean matches(InferableServerProfile hints, Set<String> namespaces)
        {
            return this.hints.equals(hints) && this.namespaces.equals(namespaces);
        }
    }
}
