package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIAsset;
import tech.illuin.wombat.core.module.AssetVersions;
import tech.illuin.wombat.core.asset.configuration.NamespacesConfiguration;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.profile.ServerProfile;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
    private final AssetVersions versions;
    private final KubernetesProfileInference inference;
    private final Duration ttl;
    private final Clock clock;
    private Inferred inferred;

    /**
     * @param versions tells the namespaces an asset polled over the range inferred, its {@link NamespacesConfiguration}
     */
    public KubernetesProfileResolver(ClusterInventory inventory, AssetVersions versions)
    {
        this(inventory, versions, new KubernetesProfileInference(), DEFAULT_TTL, Clock.systemUTC());
    }

    public KubernetesProfileResolver(ClusterInventory inventory, AssetVersions versions, KubernetesProfileInference inference, Duration ttl, Clock clock)
    {
        this.inventory = inventory;
        this.versions = versions;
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
        return asset instanceof KubernetesAPIAsset;
    }

    /**
     * @return the inferred profile of an asset declaring an {@link InferableServerProfile}, the declared profile of an
     * asset edited to declare one and not refreshed yet
     */
    @Override
    public List<ProfilePeriod> resolve(AssetIdentity identity, ProfilePeriod declared) throws ProfileInferenceException
    {
        return List.of(ProfilePeriod.of(declared.range(), this.inferOver(identity, declared)));
    }

    /**
     * Infers the profile the cluster has now: keeping no history of what it inferred, the resolver evaluates any period
     * with it.
     */
    /**
     * @param declared a period of a single version: the namespaces are those of its configuration
     */
    private synchronized AssetProfile inferOver(AssetIdentity identity, ProfilePeriod period) throws ProfileInferenceException
    {
        AssetProfile declared = period.profile();
        if (!(declared instanceof InferableServerProfile hints))
            return declared;

        Set<String> polled = this.versions.configuration(identity, period.range(), NamespacesConfiguration.class).namespaces();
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
