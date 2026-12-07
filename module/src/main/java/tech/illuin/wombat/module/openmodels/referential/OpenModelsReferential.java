package tech.illuin.wombat.module.openmodels.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.core.term.glossary.BaseModelRelation;
import tech.illuin.wombat.core.term.glossary.Glossary.Models;
import tech.illuin.wombat.module.openmodels.OpenModelsModule;
import tech.illuin.wombat.module.openmodels.connector.OpenModelsClient;
import tech.illuin.wombat.module.openmodels.connector.model.OpenModelsPage;
import tech.illuin.wombat.module.openmodels.connector.model.OpenModelsProvider;
import tech.illuin.wombat.module.openmodels.connector.model.OpenModelsProvider.Mapping;
import tech.illuin.wombat.module.openmodels.connector.model.OpenModelsProvider.Pricing;

import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.price;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;

/**
 * The inference providers of the OpenModels registry, each followed by the models it serves, then the models, with what
 * the registry says of each.
 * <p>
 * An OpenModels provider is whoever serves a model through an API (Together AI, Amazon Bedrock…), its own developer
 * included (Anthropic, OpenAI…). A model it serves is keyed by the registry's path for it, {@code provider/model}: its
 * prices belong to that pair, never to the model.
 */
public class OpenModelsReferential implements Referential
{
    private final OpenModelsClient client;

    private static final Logger logger = LoggerFactory.getLogger(OpenModelsReferential.class);

    public OpenModelsReferential(OpenModelsClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return OpenModelsModule.VOCABULARY;
    }

    /**
     * @return every provider, each followed by the models it serves, then every model; a listing failing midway keeps
     *         what it read before, and a provider whose models cannot be read is left without
     */
    @Override
    public List<TermEntry> entries()
    {
        List<TermEntry> entries = new ArrayList<>();
        for (OpenModelsPage.Entry provider : this.list("providers", this.client::providers))
        {
            entries.add(new TermEntry(ModelProviderId.of(OpenModelsModule.VOCABULARY, provider.id()), provider.name(), Map.of()));
            entries.addAll(this.served(provider.id()));
        }
        for (OpenModelsPage.Entry model : this.list("models", this.client::models))
            entries.add(model(model));
        return entries;
    }

    private List<OpenModelsPage.Entry> list(String what, IntFunction<OpenModelsPage> fetch)
    {
        List<OpenModelsPage.Entry> listed = new ArrayList<>();
        try {
            for (int page = 1; ; page++)
            {
                OpenModelsPage response = fetch.apply(page);
                if (response == null || response.items() == null)
                    return listed;
                response.items().stream()
                    .filter(entry -> isPresent(entry.id()))
                    .forEach(listed::add);
                if (response.pagination() == null || page >= response.pagination().totalPages())
                    return listed;
            }
        }
        catch (FeignException e) {
            logger.warn("Could not list the {} of OpenModels: {}", what, e.getMessage());
            return listed;
        }
    }

    private List<TermEntry> served(String providerId)
    {
        OpenModelsProvider provider;
        try {
            provider = this.client.provider(providerId);
        }
        catch (FeignException e) {
            logger.warn("Could not list the models OpenModels provider {} serves: {}", providerId, e.getMessage());
            return List.of();
        }
        if (provider == null || provider.models() == null)
            return List.of();
        return provider.models().stream()
            .filter(mapping -> isPresent(mapping.modelId()))
            .map(mapping -> served(providerId, mapping))
            .toList();
    }

    private static TermEntry model(OpenModelsPage.Entry model)
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        if (model.contextWindow() != null)
            metadata.put(Models.CONTEXT_LENGTH.key(), numeric(model.contextWindow(), null));
        if (model.parameterCount() != null)
            metadata.put(Models.PARAMETERS.key(), numeric(model.parameterCount(), null));
        if (model.activeParameterCount() != null)
            metadata.put(Models.ACTIVE_PARAMETERS.key(), numeric(model.activeParameterCount(), null));
        return new TermEntry(ModelId.of(OpenModelsModule.VOCABULARY, model.id()), model.name(), metadata);
    }

    private static TermEntry served(String providerId, Mapping mapping)
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        metadata.put(Models.BASE_MODEL.key(), term(ModelId.of(OpenModelsModule.VOCABULARY, mapping.modelId())));
        metadata.put(Models.BASE_MODEL_RELATION.key(), BaseModelRelation.OFFERING.text());
        metadata.put(Models.PROVIDER_ID.key(), term(ModelProviderId.of(OpenModelsModule.VOCABULARY, providerId)));
        if (isPresent(mapping.providerModelName()))
            metadata.put(Models.PROVIDER_MODEL_ID.key(), text(mapping.providerModelName()));
        if (mapping.contextWindowOverride() != null)
            metadata.put(Models.CONTEXT_LENGTH.key(), numeric(mapping.contextWindowOverride(), null));
        Pricing pricing = mapping.pricing();
        Currency currency = pricing == null ? null : currency(pricing.currency());
        if (currency != null)
        {
            putPrice(metadata, Models.INPUT_PRICE, pricing.inputPerMillion(), currency);
            putPrice(metadata, Models.CACHED_INPUT_PRICE, pricing.cacheReadPerMillion(), currency);
            putPrice(metadata, Models.OUTPUT_PRICE, pricing.outputPerMillion(), currency);
        }
        return new TermEntry(ModelId.of(OpenModelsModule.VOCABULARY, providerId + "/" + mapping.modelId()), mapping.modelName(), metadata);
    }

    /* Null is an unknown price, which the registry never writes as zero */
    private static void putPrice(Map<String, MetadataValue> metadata, Models key, Double perMillion, Currency currency)
    {
        if (perMillion == null || perMillion < 0)
            return;
        metadata.put(key.key(), price(Money.of(perMillion, currency)));
    }

    /* The schema only checks for three capital letters, which not every such code is a currency */
    private static Currency currency(String code)
    {
        try {
            return code == null ? null : Currency.getInstance(code);
        }
        catch (IllegalArgumentException e) {
            logger.warn("OpenModels gives prices in {}, which is no currency: they are left out", code);
            return null;
        }
    }

    private static boolean isPresent(String value)
    {
        return value != null && !value.isBlank();
    }
}
