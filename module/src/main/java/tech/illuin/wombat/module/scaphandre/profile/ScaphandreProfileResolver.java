package tech.illuin.wombat.module.scaphandre.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.module.scaphandre.ScaphandreSettings;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.profile.ServerProfile;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileInference;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileResolver;
import tech.illuin.wombat.module.kubernetes_api.profile.ProfileInferenceException;
import tech.illuin.wombat.module.scaphandre.ScaphandreInferredProfile;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * Infers the profile of Scaphandre assets declaring an inferred one: kubernetes-api's inference sizes the nodes after
 * their capacity, which kube-state-metrics exports to Prometheus. Scaphandre tells nothing more about the hardware.
 * <p>
 * The profile is kept for {@code ttl}, so that evaluations do not each query Prometheus. A failed inference is not kept,
 * and is attempted again on the next evaluation.
 */
public final class ScaphandreProfileResolver implements WombatProfileResolver
{
    private final ClusterInventory inventory;
    private final KubernetesProfileInference inference;
    private final Duration ttl;
    private final Clock clock;
    private Inferred inferred;

    /**
     * @param selector label matchers added to the series selector, none when null
     */
    public ScaphandreProfileResolver(PrometheusClient client, String selector)
    {
        this(new ScaphandreClusterInventory(client, selector), new KubernetesProfileInference(), KubernetesProfileResolver.DEFAULT_TTL, Clock.systemUTC());
    }

    public ScaphandreProfileResolver(ClusterInventory inventory, KubernetesProfileInference inference, Duration ttl, Clock clock)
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
        return asset.settings() instanceof ScaphandreSettings;
    }

    /**
     * @return the inferred profile of an asset declaring a {@link ScaphandreInferredProfile}, the declared profile of an
     * asset edited to declare one and not refreshed yet
     */
    @Override
    public AssetProfile resolve(AssetIdentity identity, AssetProfile declared, Settings settings) throws ProfileInferenceException
    {
        return this.infer(declared, (ScaphandreSettings) settings);
    }

    /**
     * Infers the profile the cluster has now, within the namespaces of {@code settings}: what it inferred before is a
     * host's history.
     */
    private synchronized AssetProfile infer(AssetProfile declared, ScaphandreSettings settings) throws ProfileInferenceException
    {
        if (!(declared instanceof ScaphandreInferredProfile hints))
            return declared;

        Set<String> namespaces = settings.namespaces();
        Instant now = this.clock.instant();
        if (this.inferred != null && this.inferred.matches(hints, namespaces) && now.isBefore(this.inferred.expiry()))
            return this.inferred.profile();

        ServerProfile profile = this.inference.infer(this.inventory, namespaces, hints);
        this.inferred = new Inferred(hints, namespaces, profile, now.plus(this.ttl));
        return profile;
    }

    /* Keyed by the hints and namespaces the inference was made for, which an asset update may change. */
    private record Inferred(
        ScaphandreInferredProfile hints,
        Set<String> namespaces,
        ServerProfile profile,
        Instant expiry
    ) {
        boolean matches(ScaphandreInferredProfile hints, Set<String> namespaces)
        {
            return this.hints.equals(hints) && this.namespaces.equals(namespaces);
        }
    }
}
