package tech.illuin.wombat.module.kepler.profile;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.module.kepler.KeplerAsset;
import tech.illuin.wombat.core.module.AssetVersions;
import tech.illuin.wombat.core.asset.configuration.NamespacesConfiguration;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ServerProfile;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.module.kepler.KeplerInferredProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory;
import tech.illuin.wombat.module.kubernetes_api.profile.InferredBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileInference;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileResolver;
import tech.illuin.wombat.module.kubernetes_api.profile.ProfileInferenceException;
import tech.illuin.wombat.module.kubernetes_api.profile.ResourceAmount;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.matchers;

/**
 * Infers the profile of Kepler assets declaring an inferred one, from Prometheus: kubernetes-api's inference sizes the
 * nodes after their capacity from kube-state-metrics, then Kepler tells their CPUs and GPUs. Without kube-state-metrics,
 * the nodes are sized after Kepler's CPUs alone, their memory assumed.
 * <p>
 * The profile is kept for {@code ttl}, so that evaluations do not each query Prometheus. A failed inference is not kept,
 * and is attempted again on the next evaluation.
 */
public final class KeplerProfileResolver implements WombatProfileResolver
{
    private final PrometheusClient client;
    private final ClusterInventory inventory;
    private final String selector;
    private final KubernetesProfileInference inference;
    private final Duration ttl;
    private final Clock clock;
    private final AssetVersions versions;
    private Inferred inferred;

    private static final String CPU_INFO = "count by (node_name, model_name, physical_id, core_id) (kepler_node_cpu_info{%s})";
    private static final String GPU_INFO = "count by (node_name, gpu_name) (kepler_node_gpu_info{%s})";
    private static final String UNKNOWN_DISKS = "Disks are unknown, the impact model's default ones are assumed";

    private static final Logger logger = LoggerFactory.getLogger(KeplerProfileResolver.class);

    /**
     * @param selector label matchers added to every series selector, none when null
     */
    public KeplerProfileResolver(PrometheusClient client, String selector, AssetVersions versions)
    {
        this(client, new KeplerClusterInventory(client, selector), selector, new KubernetesProfileInference(), KubernetesProfileResolver.DEFAULT_TTL, Clock.systemUTC(), versions);
    }

    public KeplerProfileResolver(
        PrometheusClient client,
        ClusterInventory inventory,
        String selector,
        KubernetesProfileInference inference,
        Duration ttl,
        Clock clock,
        AssetVersions versions
    ) {
        this.versions = versions;
        this.client = client;
        this.inventory = inventory;
        this.selector = selector;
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
        return asset instanceof KeplerAsset;
    }

    /**
     * @return the inferred profile of an asset declaring a {@link KeplerInferredProfile}, the declared profile of an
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
        if (!(declared instanceof KeplerInferredProfile hints))
            return declared;

        Set<String> namespaces = this.versions.configuration(identity, period.range(), NamespacesConfiguration.class).namespaces();
        Instant now = this.clock.instant();
        if (this.inferred != null && this.inferred.matches(hints, namespaces) && now.isBefore(this.inferred.expiry()))
            return this.inferred.profile();

        ServerProfile profile = this.infer(hints, namespaces);
        this.inferred = new Inferred(hints, namespaces, profile, now.plus(this.ttl));
        return profile;
    }

    private ServerProfile infer(KeplerInferredProfile hints, Set<String> namespaces) throws ProfileInferenceException
    {
        Map<String, KeplerNodeHardware> nodes = this.readHardware();
        Optional<Map.Entry<KeplerNodeHardware, Long>> dominant = KeplerNodeHardware.dominant(nodes);

        try {
            ServerProfile profile = this.inference.infer(this.inventory, namespaces, hints);
            if (!(profile instanceof InferredBareServerProfile sized) || dominant.isEmpty())
                return profile;

            KeplerNodeHardware hardware = dominant.get().getKey();
            List<String> warnings = new ArrayList<>(sized.warnings());
            warnings.addAll(mixedHardware(dominant.get().getValue(), nodes.size()));
            /* The most common capacity and the most common hardware may be of different nodes */
            if (hardware.processors() != sized.cpu().vcpu())
            {
                logger.info("Not refining the inferred profile of {} vCPU with the hardware Kepler reads on most nodes: {}", sized.cpu().vcpu(), hardware);
                warnings.add("The CPUs Kepler reads on most nodes (" + hardware.processors() + " logical) are not those of the nodes profiled ("
                    + sized.cpu().vcpu() + " vCPU): the processors are sized after the nodes' capacity");
                return new KeplerInferredServerProfile(sized.location(), sized.lifespan(), sized.cpu(), sized.ram(), null, sized.nodeCount(), sized.origin(), warnings);
            }

            logger.info("Refining the inferred profile with the hardware Kepler reads: {}", hardware);
            return new KeplerInferredServerProfile(
                sized.location(),
                sized.lifespan(),
                hardware.cpu(sized.cpu()),
                sized.ram(),
                hardware.gpu(),
                sized.nodeCount(),
                sized.origin(),
                warnings
            );
        }
        catch (ProfileInferenceException e) {
            if (dominant.isEmpty())
                throw new ProfileInferenceException(e.getMessage() + "; no CPU reported by Kepler", e);
            return this.fromKepler(hints, dominant.get().getKey(), dominant.get().getValue(), nodes.size(), e.getMessage());
        }
    }

    /*
     * Sized like a quota without memory in kubernetes-api's inference: the logical CPUs, at
     * KubernetesProfileInference.DEFAULT_MEMORY_BYTES_PER_CORE each.
     */
    private ServerProfile fromKepler(KeplerInferredProfile hints, KeplerNodeHardware hardware, long nodeCount, int allNodes, String reason)
    {
        Country location = hints.location() != null ? hints.location() : KubernetesProfileInference.DEFAULT_LOCATION;
        Lifetime lifespan = hints.lifespan() != null ? hints.lifespan() : KubernetesProfileInference.DEFAULT_LIFESPAN;
        List<String> warnings = new ArrayList<>();
        if (hints.location() == null)
            warnings.add("No location set, the world average is assumed");
        if (hints.lifespan() == null)
            warnings.add("No lifespan set, " + KubernetesProfileInference.DEFAULT_LIFESPAN.asText() + " is assumed");
        warnings.addAll(mixedHardware(nodeCount, allNodes));
        warnings.add("Node capacity unknown, kube-state-metrics telling none: the CPUs Kepler reads are used, with 4 GiB of memory per logical CPU assumed");
        warnings.add(UNKNOWN_DISKS);

        InferredBareServerProfile sized = InferredBareServerProfile.of(
            new ResourceAmount(hardware.processors(), hardware.processors() * KubernetesProfileInference.DEFAULT_MEMORY_BYTES_PER_CORE),
            location, lifespan, (int) nodeCount, KeplerProfileOrigin.KEPLER_CPU_INFO, warnings
        );
        logger.info("Inferred a bare server profile from the CPUs Kepler reads on {} node(s), the nodes' capacity being unknown ({}): {}", nodeCount, reason, hardware);
        return new KeplerInferredServerProfile(
            location,
            lifespan,
            hardware.cpu(sized.cpu()),
            sized.ram(),
            hardware.gpu(),
            sized.nodeCount(),
            sized.origin(),
            sized.warnings()
        );
    }

    private Map<String, KeplerNodeHardware> readHardware() throws ProfileInferenceException
    {
        String matchers = matchers(this.selector);
        try {
            return KeplerNodeHardware.read(this.client.query(CPU_INFO.formatted(matchers)), this.client.query(GPU_INFO.formatted(matchers)));
        }
        catch (FeignException | MissingSecretException e) {
            throw new ProfileInferenceException("Cannot read the nodes' hardware from Prometheus: " + e.getMessage(), e);
        }
    }

    private static List<String> mixedHardware(long nodeCount, int allNodes)
    {
        if (nodeCount >= allNodes)
            return List.of();
        return List.of("Nodes' CPUs and GPUs are of several kinds, only the most common one is profiled (" + nodeCount + " out of " + allNodes + " nodes)");
    }

    /* Keyed by the hints and namespaces the inference was made for, which an asset update may change. */
    private record Inferred(
        KeplerInferredProfile hints,
        Set<String> namespaces,
        ServerProfile profile,
        Instant expiry
    ) {
        boolean matches(KeplerInferredProfile hints, Set<String> namespaces)
        {
            return this.hints.equals(hints) && this.namespaces.equals(namespaces);
        }
    }
}
