package tech.illuin.wombat.module.llm_openrouter.cost;

import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.module.AssetVersions;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.LLMProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.cost.commons.AssetCost;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.core.term.TermResolution.Match;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.glossary.Glossary.Models;
import tech.illuin.wombat.module.llm_metrics.cost.LLMSpendServiceCost;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

/**
 * Prices each LLM service at the spend its activity carries, or else its tokens at the prices the {@code openrouter}
 * vocabulary gives its model, as the {@link TermResolver} tells them. A service with neither is left out of the cost,
 * with a warning.
 */
public class LLMOpenRouterCostResolver implements WombatEvaluationResolver
{
    private final TermResolver terms;
    private final AssetVersions versions;

    private static final double MILLION = 1_000_000d;

    public LLMOpenRouterCostResolver(TermResolver terms, AssetVersions versions)
    {
        this.versions = versions;
        this.terms = terms;
    }

    /**
     * Serves the assets declaring an LLM profile, so that the other cost modules serve the others: an LLM asset declares
     * one whatever the period, which {@link #acceptProfile(AssetProfile)} still checks.
     */
    @Override
    public boolean accept(Asset asset)
    {
        return asset.profile() instanceof LLMProfile;
    }

    @Override
    public boolean acceptProfile(AssetProfile profile)
    {
        return profile instanceof LLMProfile;
    }

    @Override
    public AssetEvaluation resolve(AssetIdentity identity, AssetProfile profile, ActivityData activity)
    {
        AssetType type = this.versions.type(identity);
        LLMActivityData llmActivityData = (LLMActivityData) activity;

        List<ServiceCost> serviceCosts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Map.Entry<String, LLMServiceActivity> entry : llmActivityData.services().entrySet())
        {
            String serviceId = entry.getKey();
            LLMServiceActivity service = entry.getValue();

            if (!service.spend().isEmpty())
            {
                serviceCosts.add(new LLMSpendServiceCost(serviceId, type, profile, service.spend()));
                continue;
            }

            ModelId model = service.model() != null ? service.model() : ModelId.of(serviceId);
            /* A term matched by its key alone would name another model by chance only */
            Optional<TermResolution> resolution = this.terms.resolve(model, LLMOpenRouterModule.VOCABULARY).filter(found -> found.match() != Match.GUESSED);
            if (resolution.isEmpty())
            {
                warnings.add("OpenRouter has no known equivalent of model " + model + ": service " + serviceId + " is left out of the cost");
                continue;
            }
            /* A snapshot names the same model; another variant, e.g. a provider's offering, has prices of its own */
            if (resolution.get().match() == Match.APPROXIMATED && resolution.get().relation() != VariantRelation.SNAPSHOT)
            {
                warnings.add("OpenRouter knows model " + model + " only by its " + resolution.get().relation().key() + " relation, which is priced otherwise: service " + serviceId + " is left out of the cost");
                continue;
            }
            ModelId pricedAs = (ModelId) resolution.get().term();
            TermEntry listed = resolution.get().entry();
            Optional<Money> inputPrice = price(listed, Models.INPUT_PRICE.key());
            Optional<Money> outputPrice = price(listed, Models.OUTPUT_PRICE.key());
            if (inputPrice.isEmpty() || outputPrice.isEmpty())
            {
                warnings.add("OpenRouter gives no fixed price for model " + pricedAs + ": service " + serviceId + " is left out of the cost");
                continue;
            }
            Money cachedInputPrice = price(listed, Models.CACHED_INPUT_PRICE.key()).orElse(inputPrice.get());
            serviceCosts.add(cost(type, profile, serviceId, pricedAs, inputPrice.get(), cachedInputPrice, outputPrice.get(), service.tokens()));
        }

        Money cost = Money.sum(serviceCosts.stream().map(ServiceCost::cost).toList());
        return new AssetCost(identity, cost, serviceCosts, activity.range(), warnings);
    }

    /* The cached part of the input is counted in the input; prices are per million tokens, each in its own currency */
    private static LLMOpenRouterServiceCost cost(
        AssetType type,
        AssetProfile profile,
        String serviceId,
        ModelId pricedAs,
        Money inputPrice,
        Money cachedInputPrice,
        Money outputPrice,
        TokenUsage tokens
    ) {
        long cached = tokens.by(CACHED_INPUT).orElse(0L);
        long uncached = Math.max(0L, tokens.by(INPUT).orElse(0L) - cached);
        Money cost = inputPrice.multiply(uncached / MILLION)
            .plus(cachedInputPrice.multiply(cached / MILLION))
            .plus(outputPrice.multiply(tokens.by(OUTPUT).orElse(0L) / MILLION));

        return new LLMOpenRouterServiceCost(
            serviceId,
            type,
            profile,
            cost,
            pricedAs,
            inputPrice,
            cachedInputPrice,
            outputPrice,
            tokens
        );
    }

    private static Optional<Money> price(TermEntry entry, String key)
    {
        return entry.metadata().get(key) instanceof MetadataValue.Price price ? Optional.of(price.money()) : Optional.empty();
    }
}
