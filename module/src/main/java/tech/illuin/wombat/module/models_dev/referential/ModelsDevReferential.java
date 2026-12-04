package tech.illuin.wombat.module.models_dev.referential;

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
import tech.illuin.wombat.core.term.glossary.Choice;
import tech.illuin.wombat.core.term.glossary.Glossary.Chapter;
import tech.illuin.wombat.core.term.glossary.Glossary.Models;
import tech.illuin.wombat.module.models_dev.ModelsDevModule;
import tech.illuin.wombat.module.models_dev.connector.ModelsDevClient;
import tech.illuin.wombat.module.models_dev.connector.model.ModelsDevProvider;
import tech.illuin.wombat.module.models_dev.connector.model.ModelsDevProvider.Model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.price;

/**
 * The labs of the models.dev catalog, and their models by canonical id, e.g. {@code modelsdev:anthropic} and
 * {@code modelsdev:anthropic/claude-opus-4-5}, with what the catalog says of each.
 * <p>
 * The catalog lists its models per provider, under each provider's own id. Only the canonical ids name a model whoever
 * serves it, so they alone are listed: the providers' own ids are what translations link them to.
 */
public class ModelsDevReferential implements Referential
{
    private final ModelsDevClient client;

    /* The currency models.dev quotes its catalog in */
    private static final Currency CURRENCY = Currency.getInstance("USD");
    private static final Logger logger = LoggerFactory.getLogger(ModelsDevReferential.class);

    public ModelsDevReferential(ModelsDevClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return ModelsDevModule.VOCABULARY;
    }

    /**
     * @return every lab, each followed by its models, sorted; none when the catalog cannot be fetched
     */
    @Override
    public List<TermEntry> entries()
    {
        Map<String, ModelsDevProvider> catalog;
        try {
            catalog = this.client.catalog();
        }
        catch (FeignException e) {
            logger.warn("Could not fetch the models.dev catalog: {}", e.getMessage());
            return List.of();
        }

        /* By lab, then by canonical id: the model as each provider serves it */
        SortedMap<String, SortedMap<String, List<Served>>> servedByLab = new TreeMap<>();
        catalog.forEach((provider, listing) -> listing.models().forEach((id, model) -> {
            String canonical = model.canonicalModelId();
            int slash = canonical == null ? -1 : canonical.indexOf('/');
            if (slash > 0 && slash < canonical.length() - 1)
            {
                servedByLab.computeIfAbsent(canonical.substring(0, slash), lab -> new TreeMap<>())
                    .computeIfAbsent(canonical, key -> new ArrayList<>())
                    .add(new Served(provider, id, model));
            }
        }));

        List<TermEntry> entries = new ArrayList<>();
        servedByLab.forEach((lab, models) -> {
            ModelsDevProvider labListing = catalog.get(lab);
            entries.add(new TermEntry(ModelProviderId.of(ModelsDevModule.VOCABULARY, lab), labListing == null ? null : labListing.name(), Map.of()));
            models.forEach((canonical, served) -> entries.add(entry(lab, labListing, canonical, served)));
        });
        return entries;
    }

    /*
     * Name, modalities and limits vary with who serves the model: the lab's own figures are taken when it serves it,
     * otherwise those most providers give. Prices are the lab's own only: a reseller's are not the model's.
     * The catalog leaves some of a lab's own entries unlinked, e.g. Anthropic's claude-fable-5: the lab's entry under
     * the canonical id's model part then stands for it.
     */
    private static TermEntry entry(String lab, ModelsDevProvider labListing, String canonical, List<Served> served)
    {
        String key = canonical.substring(lab.length() + 1);
        Optional<Served> ownListing = served.stream()
            .filter(listing -> listing.provider().equals(lab))
            .min(Comparator.comparing((Served listing) -> !listing.id().equals(key)));
        Model own = ownListing
            .map(Served::model)
            .or(() -> Optional.ofNullable(labListing)
                .map(listing -> listing.models().get(key))
                .filter(model -> model.canonicalModelId() == null))
            .orElse(null);
        List<Model> models = served.stream().map(Served::model).toList();

        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        /* The prices are the lab's own, so the lab is the provider, when it serves the model */
        if (own != null)
        {
            metadata.put(Models.PROVIDER_ID.key(), MetadataValue.term(ModelProviderId.of(ModelsDevModule.VOCABULARY, lab)));
            metadata.put(Models.PROVIDER_MODEL_ID.key(), MetadataValue.text(ownListing.map(Served::id).orElse(key)));
        }
        put(metadata, Models.FAMILY.key(), pick(own, models, Model::family), MetadataValue::text);
        put(metadata, Models.RELEASE_DATE.key(), releaseDate(pick(own, models, Model::releaseDate)), MetadataValue::timestamp);
        put(metadata, Models.OPEN_WEIGHTS.key(), pick(own, models, Model::openWeights), MetadataValue::flag);
        put(metadata, Models.REASONING.key(), pick(own, models, Model::reasoning), MetadataValue::flag);
        put(metadata, Models.INPUT_MODALITIES.key(), choices(Models.INPUT_MODALITIES, pick(own, models, model -> model.modalities().input())), MetadataValue::items);
        put(metadata, Models.OUTPUT_MODALITIES.key(), choices(Models.OUTPUT_MODALITIES, pick(own, models, model -> model.modalities().output())), MetadataValue::items);
        put(metadata, Models.CONTEXT_LENGTH.key(), pick(own, models, model -> model.limit().context()), tokens -> numeric(tokens, null));
        put(metadata, Models.OUTPUT_LENGTH.key(), pick(own, models, model -> model.limit().output()), tokens -> numeric(tokens, null));
        if (own != null)
        {
            put(metadata, Models.INPUT_PRICE.key(), own.cost().input(), ModelsDevReferential::usd);
            put(metadata, Models.CACHED_INPUT_PRICE.key(), own.cost().cacheRead(), ModelsDevReferential::usd);
            put(metadata, Models.CACHE_WRITE_PRICE.key(), own.cost().cacheWrite(), ModelsDevReferential::usd);
            put(metadata, Models.OUTPUT_PRICE.key(), own.cost().output(), ModelsDevReferential::usd);
        }
        return new TermEntry(ModelId.of(ModelsDevModule.VOCABULARY, canonical), pick(own, models, Model::name), metadata);
    }

    /* The lab's own value when it gives one, otherwise the value most providers give, the first given on a tie */
    private static <T> T pick(Model own, List<Model> models, Function<Model, T> field)
    {
        T value = own == null ? null : field.apply(own);
        if (value != null)
            return value;
        return models.stream()
            .map(field)
            .filter(Objects::nonNull)
            .collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting()))
            .entrySet().stream()
            .max(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey)
            .orElse(null);
    }

    private static <T> void put(Map<String, MetadataValue> metadata, String key, T value, Function<T, MetadataValue> as)
    {
        if (value != null)
            metadata.put(key, as.apply(value));
    }

    /* A month stands for its first day; a date the catalog mistypes is left out rather than failing the listing */
    private static Instant releaseDate(String value)
    {
        if (value == null)
            return null;
        try {
            LocalDate date = value.length() == 7 ? YearMonth.parse(value).atDay(1) : LocalDate.parse(value);
            return date.atStartOfDay(ZoneOffset.UTC).toInstant();
        }
        catch (DateTimeParseException e) {
            return null;
        }
    }

    /* The values the chapter knows, null when it knows none of them so that the key is left out */
    private static List<MetadataValue> choices(Chapter chapter, List<String> values)
    {
        if (values == null)
            return null;
        List<MetadataValue> known = values.stream()
            .filter(Objects::nonNull)
            .map(chapter::choice)
            .flatMap(Optional::stream)
            .map(Choice::text)
            .distinct()
            .toList();
        return known.isEmpty() ? null : known;
    }

    private static MetadataValue usd(Double perMillionTokens)
    {
        return price(Money.of(perMillionTokens, CURRENCY));
    }

    private record Served(String provider, String id, Model model) {}
}
