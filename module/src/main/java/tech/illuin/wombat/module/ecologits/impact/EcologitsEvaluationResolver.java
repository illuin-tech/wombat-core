package tech.illuin.wombat.module.ecologits.impact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.llm.LLMProfile;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.MetadataValue.TermValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.TermResolution.Match;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClient;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationRequest;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse;
import tech.illuin.wombat.module.ecologits.referential.EcologitsReferential;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.evaluation.impact.commons.Footprint;
import tech.illuin.wombat.core.evaluation.impact.commons.ImpactProvider;
import tech.illuin.wombat.core.evaluation.impact.commons.ServiceImpact;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMImpact;
import tech.illuin.wombat.core.module.Settings;

import java.util.*;

import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

public class EcologitsEvaluationResolver implements WombatEvaluationResolver
{
    private final EcologitsClient client;
    private final AssetType type;
    private final TermResolver terms;
    private final Country defaultLocation;

    /** Ecologits' world electricity mix, ISO 3166 having no code for the world. */
    private static final String WORLD_ZONE = "WOR";
    private static final Logger logger = LoggerFactory.getLogger(EcologitsEvaluationResolver.class);

    public EcologitsEvaluationResolver(EcologitsClient client, TermResolver terms, AssetType type, Country defaultLocation)
    {
        this.type = type;
        this.client = client;
        this.terms = terms;
        this.defaultLocation = defaultLocation != null ? defaultLocation : Country.WORLD;
    }

    @Override
    public boolean acceptProfile(Profile profile)
    {
        return profile instanceof LLMProfile;
    }

    @Override
    public AssetEvaluation resolve(AssetIdentity identity, Profile evaluated, Settings settings, ActivityData activity) throws WombatEvaluationException
    {
        LLMProfile profile = (LLMProfile) evaluated;
        LLMActivityData llmActivityData = (LLMActivityData) activity;

        List<ServiceImpact> serviceImpacts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Map.Entry<String, LLMServiceActivity> entry : llmActivityData.services().entrySet())
        {
            String serviceId = entry.getKey();
            LLMServiceActivity serviceActivity = entry.getValue();

            Optional<Long> outputTokens = serviceActivity.tokens().by(OUTPUT);
            if (outputTokens.isEmpty())
            {
                logger.warn("Provided activity data for service {} has no output tokens measured, which Ecologits needs", serviceId);
                warnings.add("Ecologits needs output tokens, and none are measured: service " + serviceId + " is left out of the impact");
                continue;
            }
            if (serviceActivity.requestCount() <= 0 || outputTokens.get() <= 0)
            {
                logger.warn(
                    "Provided activity data for service {} was measured at 0 on one or more key metrics (requestCount={}, outputTokenCount={})",
                    serviceId, serviceActivity.requestCount(), outputTokens.get()
                );
                continue;
            }

            ModelProviderId provider = serviceActivity.provider();
            ModelId model = serviceActivity.model() != null ? serviceActivity.model() : ModelId.of(serviceId);
            /* We estimate a mean token count per request */
            long tokenPerRequest = Math.round(outputTokens.get() / serviceActivity.requestCount());

            /* Ecologits knows its models by the ids of their vendors' APIs, and estimates each under the provider listing it */
            Optional<TermEntry> ecologitsModel = this.model(model);
            Optional<EcologitsEstimationRequest.Provider> ecologitsProvider = ecologitsModel.flatMap(EcologitsEvaluationResolver::listedUnder);
            if (ecologitsProvider.isEmpty())
            {
                logger.warn("Ecologits does not list model {} of service {} (asset {}), the service is left out of the impact", model, serviceId, identity.id());
                warnings.add("Ecologits does not list model " + model + ": service " + serviceId + " is left out of the impact");
                continue;
            }

            String modelName = ecologitsModel.map(TermEntry::term).map(Term::key).orElseThrow();
            Country location = this.locate(serviceActivity.location(), serviceId, warnings);
            EcologitsEstimationResponse estimation = this.estimate(ecologitsProvider.get(), modelName, location, tokenPerRequest);
            if (!validate(estimation))
            {
                logger.error("Ecologits returned no impact estimation for model {} of provider {} (asset {}), the model may not be registered in Ecologits", model, ecologitsProvider.get(), identity.id());
                warnings.add("Ecologits has no estimation for model " + model + " of provider " + ecologitsProvider.get() + ": service " + serviceId + " is left out of the impact");
                continue;
            }

            Footprint footprint = this.convert(estimation).multiply(serviceActivity.requestCount());

            ServiceImpact serviceImpact = new LLMImpact(
                serviceId,
                type,
                profile,
                provider,
                model,
                location,
                footprint,
                serviceActivity.tokens(),
                serviceActivity.requestCount()
            );
            serviceImpacts.add(serviceImpact);
        }

        Comparator<ServiceImpact> comparator = Comparator.comparingDouble(
            si -> si.footprint().gwp().totalValue()
        );
        serviceImpacts.sort(comparator.reversed());

        List<Footprint> footprints = serviceImpacts.stream().map(ServiceImpact::footprint).toList();
        Footprint globalFootprint = Footprint.sum(footprints);

        return new AssetImpact(
            identity,
            globalFootprint,
            serviceImpacts,
            ImpactProvider.ECOLOGITS,
            activity.range(),
            ProfileOrigin.DECLARED,
            warnings
        );
    }

    /* A quantized copy computes otherwise than its model: it is estimated under its own key, when Ecologits lists it, rather than as its model */
    private Optional<TermEntry> model(ModelId model)
    {
        Optional<TermResolution> resolution = this.terms.resolve(model, EcologitsModule.VOCABULARY);
        if (resolution.isPresent() && resolution.get().match() == Match.APPROXIMATED && !resolution.get().relation().sameWeights())
            return this.terms.entry(model.in(EcologitsModule.VOCABULARY));
        return resolution.map(TermResolution::entry);
    }

    private static Optional<EcologitsEstimationRequest.Provider> listedUnder(TermEntry model)
    {
        return Optional.ofNullable(model.metadata().get(EcologitsReferential.PROVIDER_KEY))
            .filter(TermValue.class::isInstance)
            .flatMap(provider -> EcologitsEstimationRequest.Provider.forKey(((TermValue) provider).term().key()));
    }

    private EcologitsEstimationResponse estimate(EcologitsEstimationRequest.Provider provider, String modelName, Country location, long outputTokenCount)
    {
        EcologitsEstimationRequest request = new EcologitsEstimationRequest(
            provider,
            modelName,
            outputTokenCount,
            electricityMixZone(location)
        );
        return this.client.estimate(request);
    }

    /**
     * @return the location of a service, the module's default one when it is located in the world (or nowhere), with a
     *     warning added to {@code warnings} then
     */
    private Country locate(Country location, String serviceId, List<String> warnings)
    {
        if (location != null && location != Country.WORLD)
            return location;
        if (this.defaultLocation != Country.WORLD)
            warnings.add("Service " + serviceId + " is located in the world: the module's default location, " + this.defaultLocation.alpha3() + ", is assumed");
        return this.defaultLocation;
    }

    /**
     * @return the zone of Ecologits' electricity mix: its world average for the world; {@link Country#EUROPE} is sent as
     *     is, as {@code EEE}
     */
    private static String electricityMixZone(Country location)
    {
        return location == Country.WORLD ? WORLD_ZONE : location.alpha3();
    }

    private static boolean validate(EcologitsEstimationResponse response)
    {
        if (response == null || response.impacts() == null)
            return false;
        EcologitsEstimationResponse.Impacts impacts = response.impacts();
        return impacts.energy() != null && impacts.gwp() != null && impacts.pe() != null && impacts.adpe() != null;
    }

    private Footprint convert(EcologitsEstimationResponse response)
    {
        EcologitsEstimationResponse.Impacts impacts = response.impacts();
        EcologitsEstimationResponse.Usage usage = impacts.usage();
        EcologitsEstimationResponse.Embodied embodied = impacts.embodied();
        return new Footprint(
            convert(impacts.gwp(), usage == null ? null : usage.gwp(), embodied == null ? null : embodied.gwp()),
            convert(impacts.pe(), usage == null ? null : usage.pe(), embodied == null ? null : embodied.pe()),
            convert(impacts.adpe(), usage == null ? null : usage.adpe(), embodied == null ? null : embodied.adpe()),
            /* Energy is consumed at inference only, Ecologits reports no embodied share */
            convert(impacts.energy(), usage == null ? null : usage.energy(), null)
        );
    }

    private static Footprint.FootprintImpact convert(
        EcologitsEstimationResponse.Metric total,
        EcologitsEstimationResponse.Metric usage,
        EcologitsEstimationResponse.Metric embodied
    ) {
        float use = usage != null ? convert(usage) : convert(total);
        float emb = embodied != null ? convert(embodied) : 0f;
        return new Footprint.FootprintImpact(
            total.unit(),
            total.name(),
            new Footprint.FootprintImpact.FootprintImpactItem(emb),
            new Footprint.FootprintImpact.FootprintImpactItem(use)
        );
    }

    private static float convert(EcologitsEstimationResponse.Metric metric)
    {
        return (float) ((metric.value().min() + metric.value().max()) / 2.0);
    }
}
