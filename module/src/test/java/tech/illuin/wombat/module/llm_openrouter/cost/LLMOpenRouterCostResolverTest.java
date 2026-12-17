package tech.illuin.wombat.module.llm_openrouter.cost;

import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.Asset;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.evaluation.cost.commons.AssetCost;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.core.term.TermResolution.Match;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.llm_metrics.cost.LLMSpendServiceCost;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterSettings;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterProfile;

import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;
import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.price;
import static tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterModule.VOCABULARY;

class LLMOpenRouterCostResolverTest
{
    private static final String SONNET = "anthropic/claude-4.5-sonnet-20250929";
    private static final String QWEN = "qwen/qwen3-32b-04-28";
    private static final Currency USD = Currency.getInstance("USD");
    private static final TimeRange RANGE = new TimeRange(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"));

    private final LLMOpenRouterCostResolver resolver = new LLMOpenRouterCostResolver(new Prices(TermResolver.DIRECT), LLMOpenRouterModule.TYPE);

    @Test
    void accept_assetsWithAnLLMProfile()
    {
        assertTrue(this.resolver.accept(asset()));
        assertFalse(this.resolver.accept(Asset.of(AssetIdentity.of("a", "env", LLMOpenRouterModule.TYPE), LLMOpenRouterModule.TYPE, new NotAnLLMProfile(), new LLMOpenRouterSettings(null, null, SecretKey.of("K")))));
    }

    @Test
    void resolve_pricesEachKindOfTokenAtItsPricePerMillion()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(SONNET, service(SONNET, TokenUsage.of(INPUT, 182_000).with(CACHED_INPUT, 120_000).with(OUTPUT, 9_400)))));

        /* 62,000 uncached input tokens at $3, 120,000 cached at $0.30 and 9,400 output at $15 per million */
        LLMOpenRouterServiceCost sonnet = (LLMOpenRouterServiceCost) cost.serviceCosts().getFirst();
        assertEquals(Set.of(USD), sonnet.cost().currencies());
        assertEquals(0.363, usd(sonnet.cost()), 1e-9);
        assertEquals(ModelId.of(VOCABULARY, SONNET), sonnet.pricedAs());
        assertEquals(List.of(Money.of(3, "USD"), Money.of(0.3, "USD"), Money.of(15, "USD")), List.of(sonnet.inputPrice(), sonnet.cachedInputPrice(), sonnet.outputPrice()));
        assertEquals(SONNET, sonnet.serviceId());
        assertEquals(LLMOpenRouterModule.TYPE, sonnet.assetType());
        assertEquals(sonnet.cost(), cost.cost());
        assertEquals(RANGE, cost.range());
    }

    @Test
    void resolve_pricesCachedInputAsInput_whenTheModelHasNoCachePrice()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(QWEN, service(QWEN, TokenUsage.of(INPUT, 1_000_000).with(CACHED_INPUT, 500_000).with(OUTPUT, 1_000_000)))));

        /* 1,000,000 input tokens at $0.08 and 1,000,000 output at $0.28 per million */
        assertEquals(0.36, usd(cost.cost()), 1e-9);
    }

    @Test
    void resolve_sumsTheServices_andLeavesOutTheModelsTheCatalogDoesNotPrice()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(
            SONNET, service(SONNET, TokenUsage.of(OUTPUT, 1_000_000)),
            QWEN, service(QWEN, TokenUsage.of(OUTPUT, 1_000_000)),
            "openrouter/auto", service("openrouter/auto", TokenUsage.of(OUTPUT, 1_000_000)),
            "mistral/unknown", service("mistral/unknown", TokenUsage.of(OUTPUT, 1_000_000))
        )));

        assertEquals(Set.of(SONNET, QWEN), cost.serviceCosts().stream().map(ServiceCost::serviceId).collect(Collectors.toSet()));
        assertEquals(15.28, usd(cost.cost()), 1e-9);
        assertEquals(
            Set.of(
                "OpenRouter gives no fixed price for model openrouter:openrouter/auto: service openrouter/auto is left out of the cost",
                "OpenRouter gives no fixed price for model openrouter:mistral/unknown: service mistral/unknown is left out of the cost"
            ),
            Set.copyOf(cost.warnings())
        );
    }

    @Test
    void resolve_pricesAVariantAtItsOwnPrice_andNeverAsItsModel()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(
            SONNET + ":batch", service(SONNET + ":batch", TokenUsage.of(OUTPUT, 1_000_000)),
            QWEN + ":batch", service(QWEN + ":batch", TokenUsage.of(OUTPUT, 1_000_000))
        )));

        /* 1,000,000 output tokens at the batch price, $7.5 per million; Qwen has no batch variant in the catalog */
        assertEquals(List.of(SONNET + ":batch"), cost.serviceCosts().stream().map(ServiceCost::serviceId).toList());
        assertEquals(7.5, usd(cost.cost()), 1e-9);
        assertEquals(List.of("OpenRouter gives no fixed price for model openrouter:" + QWEN + ":batch: service " + QWEN + ":batch is left out of the cost"), cost.warnings());
    }

    /* A term matched by its key alone would name another model by chance only */
    @Test
    void resolve_leavesOutAModelOfAnotherVocabulary_unlessItIsTranslated()
    {
        LLMServiceActivity anthropic = new LLMServiceActivity(ModelProviderId.of("anthropic"), ModelId.of("anthropic:claude-sonnet-4-5"), FRANCE, TokenUsage.of(OUTPUT, 1_000_000), 1, Money.NONE);
        LLMServiceActivity guessed = new LLMServiceActivity(ModelProviderId.of("anthropic"), ModelId.of(SONNET), FRANCE, TokenUsage.of(OUTPUT, 1_000_000), 1, Money.NONE);
        Prices translating = new Prices((term, target) -> switch (term.value())
        {
            case "anthropic:claude-sonnet-4-5" -> Optional.of(new TermResolution(TermEntry.of(ModelId.of(VOCABULARY, SONNET)), Match.TRANSLATED));
            case "wombat:" + SONNET -> Optional.of(new TermResolution(TermEntry.of(ModelId.of(VOCABULARY, SONNET)), Match.GUESSED));
            default -> TermResolver.DIRECT.resolve(term, target);
        });
        Map<String, LLMServiceActivity> services = Map.of("claude-sonnet-4-5", anthropic, "guessed", guessed);

        AssetCost untranslated = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(services));
        AssetCost translated = (AssetCost) new LLMOpenRouterCostResolver(translating, LLMOpenRouterModule.TYPE).resolve(asset().identity(), asset().profile(), asset().settings(), activity(services));

        assertTrue(untranslated.serviceCosts().isEmpty());
        assertEquals(
            Set.of(
                "OpenRouter has no known equivalent of model anthropic:claude-sonnet-4-5: service claude-sonnet-4-5 is left out of the cost",
                "OpenRouter has no known equivalent of model wombat:" + SONNET + ": service guessed is left out of the cost"
            ),
            Set.copyOf(untranslated.warnings())
        );
        assertEquals(List.of("claude-sonnet-4-5"), translated.serviceCosts().stream().map(ServiceCost::serviceId).toList());
    }

    /* A dated id names the same model; a provider's offering is priced by that provider */
    @Test
    void resolve_pricesASnapshotApproximationAsTheModel_andLeavesOutAnyOtherRelation()
    {
        LLMServiceActivity undated = new LLMServiceActivity(ModelProviderId.of("anthropic"), ModelId.of("claude-sonnet-4-5"), FRANCE, TokenUsage.of(OUTPUT, 1_000_000), 1, Money.NONE);
        LLMServiceActivity offered = new LLMServiceActivity(ModelProviderId.of("groq"), ModelId.of("openmodels:groq/claude-sonnet-4-5"), FRANCE, TokenUsage.of(OUTPUT, 1_000_000), 1, Money.NONE);
        Prices approximating = new Prices((term, target) -> switch (term.value())
        {
            case "wombat:claude-sonnet-4-5" -> Optional.of(TermResolution.approximated(TermEntry.of(ModelId.of(VOCABULARY, SONNET)), VariantRelation.SNAPSHOT));
            case "openmodels:groq/claude-sonnet-4-5" -> Optional.of(TermResolution.approximated(TermEntry.of(ModelId.of(VOCABULARY, SONNET)), VariantRelation.OFFERING));
            default -> TermResolver.DIRECT.resolve(term, target);
        });

        AssetCost cost = (AssetCost) new LLMOpenRouterCostResolver(approximating, LLMOpenRouterModule.TYPE).resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of("undated", undated, "offered", offered)));

        assertEquals(List.of("undated"), cost.serviceCosts().stream().map(ServiceCost::serviceId).toList());
        assertEquals(
            List.of("OpenRouter knows model openmodels:groq/claude-sonnet-4-5 only by its offering relation, which is priced otherwise: service offered is left out of the cost"),
            cost.warnings()
        );
    }

    @Test
    void resolve_hasNoCost_whenNoServiceIsPriced()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of("mistral/unknown", service("mistral/unknown", TokenUsage.of(OUTPUT, 1)))));

        assertEquals(Money.NONE, cost.cost());
        assertTrue(cost.serviceCosts().isEmpty());
    }

    private static LLMServiceActivity service(String permaslug, TokenUsage tokens)
    {
        return new LLMServiceActivity(ModelProviderId.of(VOCABULARY, permaslug.substring(0, permaslug.indexOf('/'))), ModelId.of(VOCABULARY, permaslug), FRANCE, tokens, 1, Money.NONE);
    }

    private static LLMActivityData activity(Map<String, LLMServiceActivity> services)
    {
        return new LLMActivityData(ActivityRegime.MEASURED, RANGE, services);
    }

    private static Asset asset()
    {
        return Asset.of(AssetIdentity.of("openrouter", "prod", LLMOpenRouterModule.TYPE), LLMOpenRouterModule.TYPE, new LLMOpenRouterProfile(FRANCE, null, null, null), new LLMOpenRouterSettings(null, null, SecretKey.of("K")));
    }

    /* What OpenRouter billed is what the service cost: the list price only stands in for a spend not reported */
    @Test
    void resolve_pricesAServiceWithASpendAtIt_andTheOthersAtListPrice()
    {
        LLMServiceActivity billed = new LLMServiceActivity(
            ModelProviderId.of(VOCABULARY, "anthropic"), ModelId.of(VOCABULARY, SONNET), FRANCE, TokenUsage.of(OUTPUT, 1_000_000), 1, Money.of(12.5, "USD")
        );

        AssetCost cost = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(SONNET, billed, QWEN, service(QWEN, TokenUsage.of(OUTPUT, 1_000_000)))));

        assertEquals(12.5 + 0.28, usd(cost.cost()), 1e-9);
        assertInstanceOf(LLMSpendServiceCost.class, cost.serviceCosts().stream().filter(service -> service.serviceId().equals(SONNET)).findFirst().orElseThrow());
        assertEquals(List.of(), cost.warnings());
    }

    /* Currencies are never converted: a model priced in two costs in both */
    @Test
    void resolve_keepsTheCurrenciesOfTheCostApart()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(
            "mixed/model", service("mixed/model", TokenUsage.of(INPUT, 1_000_000).with(OUTPUT, 1_000_000)),
            QWEN, service(QWEN, TokenUsage.of(OUTPUT, 1_000_000))
        )));

        assertEquals(Set.of(USD, Currency.getInstance("EUR")), cost.cost().currencies());
        assertEquals(1.28, usd(cost.cost()), 1e-9);
        assertEquals(Optional.of(1.0), cost.cost().amount(Currency.getInstance("EUR")));
        assertEquals(List.of(), cost.warnings());
    }

    private static double usd(Money money)
    {
        return money.amount(USD).orElseThrow();
    }

    /**
     * The entries OpenRouter's referential gives, as served on 2026-12-02, trimmed to a priced model and its batch variant,
     * one with no cache price and a router; and a model priced in two currencies, which OpenRouter's is not. Its
     * resolutions carry these entries, as a host's do
     */
    private record Prices(TermResolver translation) implements TermResolver
    {
        private static final Map<Term, TermEntry> ENTRIES = Stream.of(
            entry(SONNET, Map.of("input-price", usd(3), "cached-input-price", usd(0.3), "output-price", usd(15))),
            entry(SONNET + ":batch", Map.of("input-price", usd(1.5), "cached-input-price", usd(0.15), "output-price", usd(7.5))),
            entry(QWEN, Map.of("input-price", usd(0.08), "output-price", usd(0.28))),
            entry("openrouter/auto", Map.of("router", flag(true))),
            entry("mixed/model", Map.of("input-price", usd(1), "output-price", price(Money.of(1, "EUR"))))
        ).collect(Collectors.toMap(TermEntry::term, entry -> entry));

        @Override
        public Optional<TermResolution> resolve(Term term, Vocabulary target)
        {
            return this.translation.resolve(term, target)
                .map(found -> new TermResolution(this.entry(found.term()).orElse(found.entry()), found.match(), found.relation()));
        }

        @Override
        public Optional<TermEntry> entry(Term term)
        {
            return Optional.ofNullable(ENTRIES.get(term));
        }

        private static TermEntry entry(String key, Map<String, MetadataValue> metadata)
        {
            return new TermEntry(ModelId.of(VOCABULARY, key), null, metadata);
        }

        private static MetadataValue usd(double perMillion)
        {
            return price(Money.of(perMillion, "USD"));
        }
    }

    /** A profile the resolver cannot price: not an LLM one. */
    private record NotAnLLMProfile() implements AssetProfile {}
}
