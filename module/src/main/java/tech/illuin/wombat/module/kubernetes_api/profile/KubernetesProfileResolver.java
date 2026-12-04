package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.profile.ServerProfile;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Infers the server profile of a Kubernetes asset declaring an {@link InferableServerProfile}, and keeps it for
 * {@code ttl} so that evaluations do not each query the cluster. A failed inference is not kept, and is attempted
 * again on the next evaluation.
 */
public final class KubernetesProfileResolver implements WombatProfileResolver, AutoCloseable
{
    public static final Duration DEFAULT_TTL = Duration.ofHours(1);

    private final ClusterInventory inventory;
    private final Function<Asset, Set<String>> namespaces;
    private final KubernetesProfileInference inference;
    private final Duration ttl;
    private final Clock clock;
    private Inferred inferred;

    /**
     * @param namespaces the namespaces an asset polls, all of them when empty
     */
    public KubernetesProfileResolver(ClusterInventory inventory, Function<Asset, Set<String>> namespaces)
    {
        this(inventory, namespaces, new KubernetesProfileInference(), DEFAULT_TTL, Clock.systemUTC());
    }

    public KubernetesProfileResolver(ClusterInventory inventory, Function<Asset, Set<String>> namespaces, KubernetesProfileInference inference, Duration ttl, Clock clock)
    {
        this.inventory = inventory;
        this.namespaces = namespaces;
        this.inference = inference;
        this.ttl = ttl;
        this.clock = clock;
    }

    /**
     * Serves the assets whose profile is left to infer. An edit switching an asset to or from a declared profile is
     * picked up once the asset is refreshed, which chooses its profile resolver again.
     */
    @Override
    public boolean accept(Asset asset)
    {
        return asset.profile() instanceof InferableServerProfile;
    }

    /**
     * @return the inferred profile of an asset declaring an {@link InferableServerProfile}, the declared profile of an
     * asset edited to declare one and not refreshed yet
     */
    @Override
    public List<ProfilePeriod> resolve(Asset asset, ProfilePeriod declared) throws ProfileInferenceException
    {
        return List.of(ProfilePeriod.of(declared.range(), this.resolve(asset, declared.profile())));
    }

    /**
     * Infers the profile the cluster has now: keeping no history of what it inferred, the resolver evaluates any period
     * with it.
     */
    private synchronized AssetProfile resolve(Asset asset, AssetProfile declared) throws ProfileInferenceException
    {
        if (!(declared instanceof InferableServerProfile hints))
            return declared;

        Set<String> polled = this.namespaces.apply(asset);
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
