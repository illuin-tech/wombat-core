package tech.illuin.wombat.module.kepler.profile;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.module.kepler.KeplerSettings;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.CPU;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.GPU;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.module.kepler.KeplerBareServerProfile;
import tech.illuin.wombat.module.kepler.KeplerInferredProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileInference;
import tech.illuin.wombat.module.kubernetes_api.profile.ProfileInferenceException;
import tech.illuin.wombat.module.kubernetes_api.profile.ResourceAmount;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;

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
 * Inferred on each call. Its nodes are bare servers whatever they run on, Kepler reading hardware energy meters: nodes
 * of a known cloud instance type are sized after their capacity too.
 */
public final class KeplerProfileResolver implements WombatProfileResolver
{
    private final PrometheusClient client;
    private final ClusterInventory inventory;
    private final String selector;
    private final KubernetesProfileInference inference;

    private static final String CPU_INFO = "count by (node_name, model_name, physical_id, core_id) (kepler_node_cpu_info{%s})";
    private static final String GPU_INFO = "count by (node_name, gpu_name) (kepler_node_gpu_info{%s})";
    private static final String UNKNOWN_DISKS = "Disks are unknown, the impact model's default ones are assumed";

    private static final Logger logger = LoggerFactory.getLogger(KeplerProfileResolver.class);

    /**
     * @param selector label matchers added to every series selector, none when null
     */
    public KeplerProfileResolver(PrometheusClient client, String selector)
    {
        this(client, new KeplerClusterInventory(client, selector), selector, new KubernetesProfileInference(false));
    }

    public KeplerProfileResolver(
        PrometheusClient client,
        ClusterInventory inventory,
        String selector,
        KubernetesProfileInference inference
    ) {
        this.client = client;
        this.inventory = inventory;
        this.selector = selector;
        this.inference = inference;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof KeplerSettings;
    }

    /**
     * @param declared the {@link KeplerInferredProfile} the asset declares
     * @return the profile inferred within the namespaces of {@code settings}
     */
    @Override
    public ResolvedProfile resolve(AssetIdentity identity, InferableProfile declared, Settings settings) throws ProfileInferenceException
    {
        return this.infer((KeplerInferredProfile) declared, ((KeplerSettings) settings).namespaces());
    }

    private ResolvedProfile infer(KeplerInferredProfile hints, Set<String> namespaces) throws ProfileInferenceException
    {
        Map<String, KeplerNodeHardware> nodes = this.readHardware();
        Optional<Map.Entry<KeplerNodeHardware, Long>> dominant = KeplerNodeHardware.dominant(nodes);

        try {
            ResolvedProfile resolved = this.inference.infer(this.inventory, namespaces, hints);
            // A bare server, the inference ruling out cloud instances
            BareServerProfile sized = (BareServerProfile) resolved.profile();
            if (dominant.isEmpty())
                return kepler(sized, sized.cpu(), sized.gpu(), resolved.origin(), resolved.warnings());

            KeplerNodeHardware hardware = dominant.get().getKey();
            List<String> warnings = new ArrayList<>(resolved.warnings());
            warnings.addAll(mixedHardware(dominant.get().getValue(), nodes.size()));
            /* The most common capacity and the most common hardware may be of different nodes */
            if (hardware.processors() != sized.cpu().vcpu())
            {
                logger.debug("Not refining the inferred profile of {} vCPU with the hardware Kepler reads on most nodes: {}", sized.cpu().vcpu(), hardware);
                warnings.add("The CPUs Kepler reads on most nodes (" + hardware.processors() + " logical) are not those of the nodes profiled ("
                    + sized.cpu().vcpu() + " vCPU): the processors are sized after the nodes' capacity");
                return kepler(sized, sized.cpu(), null, resolved.origin(), warnings);
            }

            logger.debug("Refining the inferred profile with the hardware Kepler reads: {}", hardware);
            return kepler(sized, hardware.cpu(sized.cpu()), hardware.gpu(), resolved.origin(), warnings);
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
    private ResolvedProfile fromKepler(KeplerInferredProfile hints, KeplerNodeHardware hardware, long nodeCount, int allNodes, String reason)
    {
        Country location = hints.location() != null ? hints.location() : KubernetesProfileInference.DEFAULT_LOCATION;
        Lifetime lifespan = hints.lifespan() != null ? hints.lifespan() : KubernetesProfileInference.DEFAULT_LIFESPAN;
        List<String> warnings = new ArrayList<>();
        if (hints.location() == null)
            warnings.add("No location set: the world average electricity mix is assumed, which can skew the use-phase impacts by a large factor; set the cluster's country");
        if (hints.lifespan() == null)
            warnings.add("No lifespan set, " + KubernetesProfileInference.DEFAULT_LIFESPAN.asText() + " is assumed");
        warnings.addAll(mixedHardware(nodeCount, allNodes));
        warnings.add("Node capacity unknown, kube-state-metrics telling none: the CPUs Kepler reads are used, with 4 GiB of memory per logical CPU assumed");
        warnings.add(UNKNOWN_DISKS);

        ResolvedProfile resolved = KubernetesProfileInference.bareServer(
            new ResourceAmount(hardware.processors(), hardware.processors() * KubernetesProfileInference.DEFAULT_MEMORY_BYTES_PER_CORE),
            location, lifespan, (int) nodeCount, KeplerProfileOrigin.KEPLER_CPU_INFO, warnings
        );
        BareServerProfile sized = (BareServerProfile) resolved.profile();
        logger.debug("Inferred a bare server profile from the CPUs Kepler reads on {} node(s), the nodes' capacity being unknown ({}): {}", nodeCount, reason, hardware);
        return kepler(sized, hardware.cpu(sized.cpu()), hardware.gpu(), resolved.origin(), resolved.warnings());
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

    /**
     * @return {@code sized} as one of Kepler's own profiles, with the processors and GPUs given
     */
    private static ResolvedProfile kepler(BareServerProfile sized, CPU cpu, GPU gpu, ProfileOrigin origin, List<String> warnings)
    {
        return new ResolvedProfile(
            new KeplerBareServerProfile(sized.location(), sized.lifespan(), cpu, sized.ram(), sized.ssd(), sized.hdd(), gpu, sized.nodeCount()),
            origin,
            warnings
        );
    }
}
