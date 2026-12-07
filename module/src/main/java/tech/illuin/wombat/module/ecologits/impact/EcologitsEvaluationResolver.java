package tech.illuin.wombat.module.ecologits.impact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.LLMProfile;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.MetadataValue.TermValue;
import tech.illuin.wombat.core.term.Term;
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

import java.util.*;

import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

public class EcologitsEvaluationResolver implements WombatEvaluationResolver
{
    private final EcologitsClient client;
    private final TermResolver terms;

    /** Ecologits' world electricity mix, ISO 3166 having no code for the world. */
    private static final String WORLD_ZONE = "WOR";
    private static final Logger logger = LoggerFactory.getLogger(EcologitsEvaluationResolver.class);

    public EcologitsEvaluationResolver(EcologitsClient client, TermResolver terms)
    {
        this.client = client;
        this.terms = terms;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.profile() instanceof LLMProfile;
    }

    @Override
    public AssetEvaluation resolve(Asset asset, ActivityData activity) throws WombatEvaluationException
    {
        LLMProfile profile = (LLMProfile) asset.profile();
        LLMActivityData llmActivityData = (LLMActivityData) activity;

        Map<String, LLMServiceActivity> targetServices = new LinkedHashMap<>();
        Set<String> serviceFilter = llmActivityData.serviceIds();
        llmActivityData.services().forEach((serviceId, serviceActivity) -> {
            if (serviceFilter == null || serviceFilter.isEmpty() || serviceFilter.contains(serviceId) || (serviceActivity.model() != null && serviceFilter.stream().anyMatch(id -> Term.reads(id, serviceActivity.model()))))
                targetServices.put(serviceId, serviceActivity);
        });

        List<ServiceImpact> serviceImpacts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Map.Entry<String, LLMServiceActivity> entry : targetServices.entrySet())
        {
            String serviceId = entry.getKey();
            LLMServiceActivity serviceActivity = entry.getValue();

            Optional<Long> outputTokens = serviceActivity.tokens().by(OUTPUT);
            if (outputTokens.isEmpty())
            {
                logger.warn("Provided activity data for service {} has no output tokens measured, which Ecologits needs", serviceId);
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
            Country location = serviceActivity.location();
            /* We estimate a mean token count per request */
            long tokenPerRequest = Math.round(outputTokens.get() / serviceActivity.requestCount());

            if (provider == null)
                throw new WombatEvaluationException("No provider specified for LLM service " + serviceId + " (asset " + asset.identity().id() + ")");

            /* Ecologits knows its models by the ids of their vendors' APIs, and estimates each under the provider listing it */
            Term ecologitsModel = this.model(model);
            Optional<EcologitsEstimationRequest.Provider> ecologitsProvider = this.listedUnder(ecologitsModel)
                .or(() -> EcologitsEstimationRequest.Provider.forKey(this.terms.resolve(provider, EcologitsModule.VOCABULARY).term().key()));
            if (ecologitsProvider.isEmpty())
            {
                logger.warn("Ecologits does not know provider {} of service {} (asset {}), the service is left out of the impact", provider, serviceId, asset.identity().id());
                warnings.add("Ecologits does not know provider " + provider + ": service " + serviceId + " is left out of the impact");
                continue;
            }

            String modelName = ecologitsModel.key();
            EcologitsEstimationResponse estimation = this.estimate(ecologitsProvider.get(), modelName, location, tokenPerRequest);
            if (!validate(estimation))
            {
                logger.error("Ecologits returned no impact estimation for model {} of provider {} (asset {}), the model may not be registered in Ecologits", model, provider, asset.identity().id());
                warnings.add("Ecologits has no estimation for model " + model + " of provider " + provider + ": service " + serviceId + " is left out of the impact");
                continue;
            }

            Footprint footprint = this.convert(estimation).multiply(serviceActivity.requestCount());

            ServiceImpact serviceImpact = new LLMImpact(
                serviceId,
                asset.type(),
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
            asset.identity(),
            globalFootprint,
            serviceImpacts,
            ImpactProvider.ECOLOGITS,
            activity.range(),
            ProfileOrigin.DECLARED,
            warnings
        );
    }

    /* A quantized copy computes otherwise than its model: it keeps its own key rather than take the model's */
    private Term model(ModelId model)
    {
        TermResolution resolution = this.terms.resolve(model, EcologitsModule.VOCABULARY);
        if (resolution.match() == Match.APPROXIMATED && !resolution.relation().sameWeights())
            return model.in(EcologitsModule.VOCABULARY);
        return resolution.term();
    }

    private Optional<EcologitsEstimationRequest.Provider> listedUnder(Term model)
    {
        return this.terms.entry(model)
            .map(entry -> entry.metadata().get(EcologitsReferential.PROVIDER_KEY))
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
