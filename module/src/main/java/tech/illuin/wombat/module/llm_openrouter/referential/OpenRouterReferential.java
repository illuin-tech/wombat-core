package tech.illuin.wombat.module.llm_openrouter.referential;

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
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule;
import tech.illuin.wombat.module.llm_openrouter.catalog.OpenRouterCatalog;
import tech.illuin.wombat.module.llm_openrouter.connector.OpenRouterClient;
import tech.illuin.wombat.module.llm_openrouter.connector.model.ModelsResponse.Model;
import tech.illuin.wombat.module.llm_openrouter.connector.model.ModelsResponse.Pricing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.price;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;

/**
 * The authors of OpenRouter's catalog, each followed by its models by permaslug and their variants, with what the catalog
 * says of each.
 */
public class OpenRouterReferential implements Referential
{
    private final OpenRouterClient client;

    /* The currency OpenRouter quotes its catalog in */
    private static final Currency CURRENCY = Currency.getInstance("USD");
    private static final Logger logger = LoggerFactory.getLogger(OpenRouterReferential.class);

    public OpenRouterReferential(OpenRouterClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return LLMOpenRouterModule.VOCABULARY;
    }

    /**
     * @return every author, each followed by its models; nothing when the catalog cannot be read
     */
    @Override
    public List<TermEntry> entries()
    {
        OpenRouterCatalog catalog;
        try {
            catalog = OpenRouterCatalog.of(this.client.models());
        }
        catch (FeignException e) {
            logger.warn("Could not list the models of OpenRouter: {}", e.getMessage());
            return List.of();
        }

        Map<String, List<TermEntry>> modelsPerAuthor = new LinkedHashMap<>();
        catalog.models().forEach((key, model) ->
            modelsPerAuthor.computeIfAbsent(OpenRouterCatalog.author(key), author -> new ArrayList<>()).add(entry(catalog, key, model))
        );

        List<TermEntry> entries = new ArrayList<>();
        modelsPerAuthor.forEach((author, models) -> {
            entries.add(TermEntry.of(ModelProviderId.of(LLMOpenRouterModule.VOCABULARY, author)));
            entries.addAll(models);
        });
        return entries;
    }

    /* A variant names its model only when the catalog lists it: a model may be listed as a variant alone, e.g. ":free" */
    private static TermEntry entry(OpenRouterCatalog catalog, String key, Model model)
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        OpenRouterCatalog.variant(key).ifPresent(variant -> {
            metadata.put("variant", text(variant));
            String permaslug = OpenRouterCatalog.permaslug(key);
            if (catalog.model(permaslug).isPresent())
            {
                metadata.put(Models.BASE_MODEL.key(), term(ModelId.of(LLMOpenRouterModule.VOCABULARY, permaslug)));
                metadata.put(Models.BASE_MODEL_RELATION.key(), BaseModelRelation.TIER.text());
            }
        });
        if (model.contextLength() != null)
            metadata.put(Models.CONTEXT_LENGTH.key(), numeric(model.contextLength(), null));
        if (model.huggingFaceId() != null && !model.huggingFaceId().isBlank())
            metadata.put(Models.HUGGINGFACE_ID.key(), term(ModelId.of(HuggingFaceModule.VOCABULARY, model.huggingFaceId())));
        Pricing pricing = model.pricing();
        if (pricing != null)
        {
            putPrice(metadata, Models.INPUT_PRICE, pricing.prompt());
            putPrice(metadata, Models.CACHED_INPUT_PRICE, pricing.inputCacheRead());
            putPrice(metadata, Models.OUTPUT_PRICE, pricing.completion());
        }
        if (key.startsWith("~"))
            metadata.put(Models.MOVING.key(), flag(true));
        if (key.startsWith("openrouter/"))
            metadata.put(Models.ROUTER.key(), flag(true));
        return new TermEntry(ModelId.of(LLMOpenRouterModule.VOCABULARY, key), model.name(), metadata);
    }

    /* Served in USD per token, written per million tokens; a negative price varies, e.g. a router's */
    private static void putPrice(Map<String, MetadataValue> metadata, Models key, BigDecimal perToken)
    {
        if (perToken == null || perToken.signum() < 0)
            return;
        metadata.put(key.key(), price(Money.of(perToken.movePointRight(6).doubleValue(), CURRENCY)));
    }
}
