package tech.illuin.wombat.module.boavizta.impact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClient;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaImpactResponse;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaInstanceConfigResponse;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaCloudInstanceImpactRequest;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaUsage;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaServerImpactRequest;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaServerProvider;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.impact.commons.*;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesImpact;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.activity.kubernetes.NanocoresCPUUsage;
import tech.illuin.wombat.core.activity.kubernetes.RelativeCPUUsage;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.profile.kubernetes.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.ServerProfile;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ServerSpecification;
import tech.illuin.wombat.core.module.Settings;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

public class BoaviztaEvaluationResolver implements WombatEvaluationResolver
{
    private final BoaviztaClient client;
    private final AssetType type;
    private final TermResolver terms;
    /** Assumed for the servers located in the world, see {@link tech.illuin.wombat.module.boavizta.BoaviztaSettings#defaultLocation()}. */
    private final Country defaultLocation;

    /** The Kubernetes metrics API reports CPU usage in nanocores, billionths of a Kubernetes CPU (one vCPU). */
    private static final double NANOCORES_PER_CORE = 1_000_000_000.0;
    private static final double FULL_LOAD = 100.0;
    private static final double FULL_USE = 1.0;
    private static final Set<String> CRITERIA = Set.of("gwp", "adp", "pe");
    /**
     * Boavizta's world average, ISO 3166 having no code for the world: a last resort, the world's average electricity
     * mix skewing the use phase of servers running in a given country, hence the evaluation's warning.
     */
    private static final String WORLD_LOCATION = "WOR";
    private static final String WORLD_WARNING = "The location is the world: its average electricity mix is used, which can skew the use-phase impacts by a large factor; set the servers' country";

    private static final Logger logger = LoggerFactory.getLogger(BoaviztaEvaluationResolver.class);

    /**
     * @param defaultLocation assumed for the servers located in the world, the world itself for its average
     */
    public BoaviztaEvaluationResolver(BoaviztaClient client, TermResolver terms, AssetType type, Country defaultLocation)
    {
        this.type = type;
        this.client = client;
        this.terms = terms;
        this.defaultLocation = defaultLocation != null ? defaultLocation : Country.WORLD;
    }

    @Override
    public boolean acceptProfile(Profile profile)
    {
        return profile instanceof ServerProfile;
    }

    @Override
    public AssetEvaluation resolve(AssetIdentity identity, Profile evaluated, Settings settings, ActivityData activity) throws WombatEvaluationException
    {
        ServerProfile profile = (ServerProfile) evaluated;
        KubernetesActivityData kubernetesActivityData = (KubernetesActivityData) activity;

        BoaviztaImpactResponse impactResponse;
        ServerSpecification specification = this.computeSpecification(profile);
        int vcpu = specification.vcpu() != null ? specification.vcpu() : 0;
        double loadPercent;
        int nodeCount;
        PowerDraw power = kubernetesActivityData.power();
        List<String> warnings = new ArrayList<>();
        if (profile.location() == Country.WORLD && this.defaultLocation == Country.WORLD)
            warnings.add(WORLD_WARNING);
        else if (profile.location() == Country.WORLD)
            warnings.add("The location is the world: the module's default location, " + this.defaultLocation.alpha3() + ", is assumed; set the servers' country");
        /* Boavizta's cloud route drops the usage location when given a measured power */
        Optional<BareServerProfile> measuredOn = Optional.of(profile)
            .filter(any -> !power.isEmpty())
            .filter(BareServerProfile.class::isInstance)
            .map(BareServerProfile.class::cast);
        if (!power.isEmpty() && measuredOn.isEmpty())
            warnings.add("The measured power is not used for cloud instances: the use phase is modelled from the CPU load");
        if (measuredOn.isPresent())
            partialCoverage(power).ifPresent(warnings::add);

        if (kubernetesActivityData.cpuUsage() instanceof RelativeCPUUsage(double ratio))
        {
            loadPercent = ratio * FULL_LOAD;
            nodeCount = profile.nodeCount();
            logger.info("Relative CPU load {}% over {} node(s)", loadPercent, nodeCount);

            impactResponse = measuredOn
                .map(bareServerProfile -> this.requestImpactFromPower(bareServerProfile, power, nodeCount))
                .orElseGet(() -> scale(this.requestImpactFromPercentage(profile, loadPercent), nodeCount));
        }
        else if (kubernetesActivityData.cpuUsage() instanceof NanocoresCPUUsage(double nanocores))
        {
            double cpuUsageCore = nanocores / NANOCORES_PER_CORE;
            loadPercent = vcpu > 0 ? cpuUsageCore / vcpu * 100.0 : 0.0;
            nodeCount = specification.nodesRequired(cpuUsageCore);
            logger.debug("Used CPU load {} ({} node(s) required)", cpuUsageCore, nodeCount);

            impactResponse = measuredOn
                .map(bareServerProfile -> this.requestImpactFromPower(bareServerProfile, power, nodeCount))
                .orElseGet(() -> this.computeImpact(profile, specification, nanocores));
        }
        else
            throw new WombatEvaluationException("Unsupported CPUUsage type: " + (kubernetesActivityData.cpuUsage() != null ? kubernetesActivityData.cpuUsage().getClass() : "null"));

        List<Share> includedShares = includedShares(kubernetesActivityData.containerShares());

        Comparator<KubernetesImpact> comparator = Comparator.comparingDouble(
            ki -> ki.footprint().gwp().totalValue()
        );
        List<ServiceImpact> serviceImpacts = includedShares.stream()
            .map(share -> new KubernetesImpact(
                share.serviceId(),
                type,
                profile,
                share.share(),
                this.convert(impactResponse, share.share(), kubernetesActivityData.range(), profile.lifespan().asHours()),
                kubernetesActivityData.containerLocations().get(share.serviceId()),
                specification,
                loadPercent,
                nodeCount,
                measuredOn.isPresent() ? power.times(share.share()) : PowerDraw.NONE
            ))
            .sorted(comparator.reversed())
            .map(ki -> (ServiceImpact) ki)
            .toList()
        ;

        Footprint globalFootprint = this.resolveGlobalFootprint(impactResponse, includedShares, kubernetesActivityData.range(), profile.lifespan().asHours());

        return new AssetImpact(
            identity,
            globalFootprint,
            serviceImpacts,
            ImpactProvider.BOAVIZTA,
            activity.range(),
            ProfileOrigin.DECLARED,
            warnings
        );
    }

    private Footprint resolveGlobalFootprint(
        BoaviztaImpactResponse providerResponse,
        List<Share> shares,
        TimeRange timeRange,
        long lifespanHours
    ) {
        double globalShare = shares.stream().mapToDouble(Share::share).sum();
        return this.convert(providerResponse, globalShare, timeRange, lifespanHours);
    }

    private static List<Share> includedShares(Map<String, Double> containerShares)
    {
        return containerShares.entrySet().stream()
            .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
            .map(share -> new Share(share.getKey(), share.getValue()))
            .toList();
    }

    /*
     * One Kubernetes CPU is one vCPU, i.e. one hardware thread, so the load is the CPUs used over the node's vCPUs. This
     * takes a vCPU for a fixed share of the hardware: a cloud instance's vCPUs are its provider's choice rather than a
     * count of physical cores, and Boavizta allocates the platform to the instance by them; a bare server's vCPUs are
     * its cores times its threads per core (2 unless declared).
     */
    private BoaviztaImpactResponse computeImpact(ServerProfile profile, ServerSpecification specs, double load)
    {
        int vcpu = specs.vcpu() != null  ? specs.vcpu() : 0;
        double cores = load / NANOCORES_PER_CORE;
        int nodeCount = specs.nodesRequired(cores);

        logger.debug("Server has {} vCPU; {} cores used spread over {} node(s)", vcpu, cores, nodeCount);

        BoaviztaImpactResponse impact = vcpu > 0
            ? this.computeImpactFromRatio(profile, cores / vcpu)
            : this.requestImpactFromPercentage(profile, 0.0);

        return new BoaviztaImpactResponse(impact.impacts(), nodeCount, impact.verbose());
    }

    private BoaviztaImpactResponse computeImpactFromRatio(ServerProfile profile, double loadRatio)
    {
        if (loadRatio <= 1.0)
            return this.requestImpactFromPercentage(profile, loadRatio * FULL_LOAD);

        int fullNodes = (int) Math.floor(loadRatio);
        double remainder = loadRatio - fullNodes;

        logger.info("Load ratio {} exceeds one node: {} node(s) at 100% + remainder {}", loadRatio, fullNodes, remainder);

        BoaviztaImpactResponse total = scale(this.requestImpactFromPercentage(profile, FULL_LOAD), fullNodes);
        if (remainder > 0)
            total = add(total, this.requestImpactFromPercentage(profile, remainder * FULL_LOAD));
        return total;
    }

    /*
     * Boavizta allocates the embedded impacts as total × duration / hours_life_time: with both set to the lifespan, the
     * response holds the whole lifespan's impacts, which convert() then prorates to the slot.
     */
    private BoaviztaImpactResponse requestImpactFromPercentage(ServerProfile profile, double loadPercentage)
    {
        long lifespanHours = profile.lifespan().asHours();
        BoaviztaUsage usage = new BoaviztaUsage(
            this.usageLocation(profile.location()),
            List.of(new BoaviztaUsage.LoadSegment(100, loadPercentage)),
            (double) lifespanHours
        );
        return switch (profile) {
            case CloudServerProfile cloud -> this.client.getInstanceImpact(
                true, (int) lifespanHours, CRITERIA,
                new BoaviztaCloudInstanceImpactRequest(this.provider(cloud), this.instanceType(cloud), usage)
            );
            case BareServerProfile server -> this.client.getServerImpact(
                true, (int) lifespanHours, CRITERIA,
                new BoaviztaServerImpactRequest(serverConfiguration(server), usage)
            );
        };
    }

    /*
     * The measured power replaces Boavizta's load model for the use phase, and is the power of all the nodes together:
     * only the embedded impacts, a node's, are scaled to the nodes the CPU usage needs. The use phase is not, the power
     * being already the nodes' sum, and it covers the nodes that ran, which may be more than the CPU usage needs: the
     * embedded impacts are allocated by usage, the use phase is what was drawn. The energy is the measured power itself,
     * used all along the range. As for the load model, the request covers the lifespan and convert() prorates it.
     */
    private BoaviztaImpactResponse requestImpactFromPower(BareServerProfile server, PowerDraw power, int nodeCount)
    {
        long lifespanHours = server.lifespan().asHours();
        BoaviztaUsage usage = new BoaviztaUsage(this.usageLocation(server.location()), null, (double) lifespanHours, power.totalWatts(), FULL_USE);
        BoaviztaImpactResponse response = this.client.getServerImpact(
            true, (int) lifespanHours, CRITERIA,
            new BoaviztaServerImpactRequest(serverConfiguration(server), usage)
        );
        logger.debug("Measured power {} W over {} node(s)", power.totalWatts(), nodeCount);

        Map<String, BoaviztaImpactResponse.Impact> impacts = new LinkedHashMap<>();
        response.impacts().forEach((key, impact) -> impacts.put(key, new BoaviztaImpactResponse.Impact(impact.unit(), impact.description(), scaleItem(impact.embedded(), nodeCount), impact.use())));
        BoaviztaImpactResponse.Verbose energy = new BoaviztaImpactResponse.Verbose(
            new BoaviztaImpactResponse.Verbose.Value(power.totalWatts()),
            new BoaviztaImpactResponse.Verbose.Value(FULL_USE)
        );
        return new BoaviztaImpactResponse(impacts, nodeCount, energy);
    }

    /*
     * The BoaviztAPI takes the measured power for the whole server's: readings of the CPU, memory or GPU alone leave out
     * the rest of it, e.g. the disks, fans and power supply.
     */
    private static Optional<String> partialCoverage(PowerDraw power)
    {
        List<PowerDraw.Part> partial = power.parts().stream()
            .filter(part -> !part.covers().contains(PowerComponent.PLATFORM))
            .toList();
        if (partial.isEmpty())
            return Optional.empty();

        List<String> components = partial.stream()
            .flatMap(part -> part.covers().stream())
            .collect(Collectors.toCollection(() -> EnumSet.noneOf(PowerComponent.class)))
            .stream()
            .map(component -> switch (component)
            {
                case CPU -> "the CPU";
                case MEMORY -> "the memory";
                case GPU -> "the GPUs";
                case PLATFORM -> "the whole server";
            })
            .toList();
        String covered = components.size() == 1
            ? components.getFirst()
            : String.join(", ", components.subList(0, components.size() - 1)) + " and " + components.getLast();
        String subject = partial.size() == power.parts().size() ? "The measured power" : "Part of the measured power";
        return Optional.of(subject + " covers " + covered + " only: the use phase leaves out the rest of the server");
    }

    private static BoaviztaServerImpactRequest.Configuration serverConfiguration(BareServerProfile server)
    {
        List<BoaviztaServerImpactRequest.Configuration.Disk> disks = new ArrayList<>();
        if (server.ssd() != null)
            disks.add(new BoaviztaServerImpactRequest.Configuration.Disk(server.ssd().units(), "ssd", server.ssd().capacity()));
        if (server.hdd() != null)
            disks.add(new BoaviztaServerImpactRequest.Configuration.Disk(server.hdd().units(), "hdd", server.hdd().capacity()));

        return new BoaviztaServerImpactRequest.Configuration(
            new BoaviztaServerImpactRequest.Configuration.CPU(server.cpu().units(), server.cpu().coreUnits(), server.cpu().name()),
            List.of(new BoaviztaServerImpactRequest.Configuration.RAM(server.ram().units(), server.ram().capacity())),
            disks.isEmpty() ? null : disks,
            server.gpu() != null ? new BoaviztaServerImpactRequest.Configuration.GPU(server.gpu().units(), server.gpu().name()) : null
        );
    }

    private static BoaviztaImpactResponse scale(BoaviztaImpactResponse response, double factor)
    {
        Map<String, BoaviztaImpactResponse.Impact> scaled = new LinkedHashMap<>();
        response.impacts().forEach((key, impact) -> scaled.put(key, scaleImpact(impact, factor)));
        return new BoaviztaImpactResponse(scaled, 0, scaleVerbose(response.verbose(), factor));
    }

    private static BoaviztaImpactResponse.Verbose scaleVerbose(BoaviztaImpactResponse.Verbose verbose, double factor)
    {
        if (verbose == null || verbose.avgPower() == null)
            return verbose;
        return new BoaviztaImpactResponse.Verbose(new BoaviztaImpactResponse.Verbose.Value(verbose.avgPower().value() * factor), verbose.useTimeRatio());
    }

    private static BoaviztaImpactResponse.Impact scaleImpact(BoaviztaImpactResponse.Impact impact, double factor)
    {
        return new BoaviztaImpactResponse.Impact(impact.unit(), impact.description(), scaleItem(impact.embedded(), factor), scaleItem(impact.use(), factor));
    }

    private static BoaviztaImpactResponse.Impact.ImpactItem scaleItem(BoaviztaImpactResponse.Impact.ImpactItem item, double factor)
    {
        if (item == null) return null;
        return new BoaviztaImpactResponse.Impact.ImpactItem((float) (item.value() * factor), (float) (item.min() * factor), (float) (item.max() * factor));
    }

    private static BoaviztaImpactResponse add(BoaviztaImpactResponse left, BoaviztaImpactResponse right)
    {
        Map<String, BoaviztaImpactResponse.Impact> sum = new LinkedHashMap<>(left.impacts());
        right.impacts().forEach((key, impact) -> sum.merge(key, impact, BoaviztaEvaluationResolver::addImpact));
        return new BoaviztaImpactResponse(sum, 0, addVerbose(left.verbose(), right.verbose()));
    }

    /* Both requests share the profile, hence the use time ratio: only the power adds up */
    private static BoaviztaImpactResponse.Verbose addVerbose(BoaviztaImpactResponse.Verbose left, BoaviztaImpactResponse.Verbose right)
    {
        if (left == null || left.avgPower() == null)
            return right;
        if (right == null || right.avgPower() == null)
            return left;
        return new BoaviztaImpactResponse.Verbose(new BoaviztaImpactResponse.Verbose.Value(left.avgPower().value() + right.avgPower().value()), left.useTimeRatio());
    }

    private static BoaviztaImpactResponse.Impact addImpact(BoaviztaImpactResponse.Impact left, BoaviztaImpactResponse.Impact right)
    {
        return new BoaviztaImpactResponse.Impact(left.unit(), left.description(), addItem(left.embedded(), right.embedded()), addItem(left.use(), right.use()));
    }

    private static BoaviztaImpactResponse.Impact.ImpactItem addItem(BoaviztaImpactResponse.Impact.ImpactItem left, BoaviztaImpactResponse.Impact.ImpactItem right)
    {
        if (left == null)
            return right;
        if (right == null)
            return left;
        return new BoaviztaImpactResponse.Impact.ImpactItem(left.value() + right.value(), left.min() + right.min(), left.max() + right.max());
    }

    public Footprint convert(BoaviztaImpactResponse impact, Double share, TimeRange range, long lifespanHours)
    {
        double prorationFactor = Duration.between(range.start(), range.end()).toSeconds() / (double) (lifespanHours * 3600L);
        return new Footprint(
            convert(impact.impacts().get("gwp"), share, prorationFactor),
            convert(impact.impacts().get("pe"), share, prorationFactor),
            convert(impact.impacts().get("adp"), share, prorationFactor),
            convert(impact.verbose(), share, range)
        );
    }

    private static Footprint.FootprintImpact convert(BoaviztaImpactResponse.Impact input, Double share, double prorationFactor)
    {
        if (input == null)
            return null;
        return new Footprint.FootprintImpact(
            input.unit(),
            input.description(),
            new Footprint.FootprintImpact.FootprintImpactItem((float) (input.embedded().value() * share * prorationFactor)),
            new Footprint.FootprintImpact.FootprintImpactItem((float) (input.use().value() * share * prorationFactor))
        );
    }

    /*
     * Boavizta has no energy criterion, but its use-phase impacts are the energy avg_power × duration × use_time_ratio
     * times the location's factors: over the time range, that energy needs no proration.
     */
    private static Footprint.FootprintImpact convert(BoaviztaImpactResponse.Verbose verbose, Double share, TimeRange range)
    {
        if (verbose == null || verbose.avgPower() == null)
            return null;
        double hours = Duration.between(range.start(), range.end()).toSeconds() / 3600.0;

        return new Footprint.FootprintImpact(
                "kWh",
                "Energy consumption",
                new Footprint.FootprintImpact.FootprintImpactItem(0f),
                new Footprint.FootprintImpact.FootprintImpactItem((float) (verbose.avgPower().value() / 1000 * hours * verbose.useTimeRatio().value() * share))
        );
    }

    public ServerSpecification computeSpecification(ServerProfile profile)
    {
        return switch (profile) {
            case CloudServerProfile cloud -> convert(this.client.getInstanceConfig(this.provider(cloud), this.instanceType(cloud)));
            case BareServerProfile server -> convert(server);
        };
    }

    private static ServerSpecification convert(BareServerProfile server)
    {
        return new ServerSpecification(
            server.cpu().vcpu(),
            server.ram().units() * server.ram().capacity(),
            server.ssd() != null ? server.ssd().units() * server.ssd().capacity() : null,
            server.hdd() != null ? server.hdd().units() * server.hdd().capacity() : 0,
            server.gpu() != null ? server.gpu().units() : 0,
            null
        );
    }

    private static ServerSpecification convert(BoaviztaInstanceConfigResponse config)
    {
        return new ServerSpecification(
            config.vcpu() == null || config.vcpu().def() == null ? 0 : config.vcpu().def(),
            config.memory() == null || config.memory().def() == null ? 0 : config.memory().def(),
            config.ssdStorage() == null || config.ssdStorage().def() == null ? 0 : config.ssdStorage().def(),
            config.hddStorage() == null || config.hddStorage().def() == null ? 0 : config.hddStorage().def(),
            config.gpuUnits() == null || config.gpuUnits().def() == null ? 0 : config.gpuUnits().def(),
            config.platform() == null || config.platform().def() == null ? null : config.platform().def()
        );
    }

    /* Boavizta knows its providers by name, and its instance types by the ids of their providers' offers */
    private BoaviztaServerProvider provider(CloudServerProfile cloud)
    {
        ServerProviderId provider = cloud.provider();
        return BoaviztaServerProvider.forKey(this.key(provider))
            .orElseThrow(() -> new IllegalArgumentException("Boavizta does not know cloud provider " + provider));
    }

    private String instanceType(CloudServerProfile cloud)
    {
        return this.key(cloud.instanceType());
    }

    /* No other vocabulary names Boavizta's terms: one that resolves to none is sent under its own key */
    private String key(Term term)
    {
        return this.terms.resolve(term, BoaviztaModule.VOCABULARY)
            .map(resolution -> resolution.term().key())
            .orElse(term.key());
    }

    /**
     * @return the location sent to the BoaviztAPI: the module's default one for a server located in the world, and
     *     Boavizta's world average when that is the world too; {@link Country#EUROPE} is sent as is, as {@code EEE}
     */
    private String usageLocation(Country location)
    {
        Country assumed = location == Country.WORLD ? this.defaultLocation : location;
        return assumed == Country.WORLD ? WORLD_LOCATION : assumed.alpha3();
    }

    private record Share(String serviceId, double share) {}
}
