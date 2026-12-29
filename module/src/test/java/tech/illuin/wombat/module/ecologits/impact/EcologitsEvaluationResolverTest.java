package tech.illuin.wombat.module.ecologits.impact;

import tech.illuin.wombat.core.module.Settings;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.llm.LLMProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClient;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationRequest;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.evaluation.impact.commons.ServiceImpact;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMImpact;
import tech.illuin.wombat.core.term.InMemoryTermResolver;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.core.term.TermResolution.Match;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.ecologits.referential.EcologitsReferential;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;
import static tech.illuin.wombat.core.term.MetadataValue.term;

class EcologitsEvaluationResolverTest
{
    private static final AssetType LLM_TYPE = AssetType.of("tech.test", "llm", ActivityRegime.MODELED, ServiceFamily.LLM);
    /* What Ecologits lists, gpt-0 included: a model it lists may still have no estimation */
    private static final TermResolver LISTING = listing(
        listed("mistral-large", "mistralai"),
        listed("gpt-4o", "openai"),
        listed("gpt-0", "openai"),
        listed("claude-sonnet-4-5", "anthropic"),
        listed("gemini-2.5-pro", "google_genai")
    );

    private final EcologitsClient dummyClient = estimating(req -> dummyResponse(req.outputTokenCount()));
    private final EcologitsEvaluationResolver resolver = new EcologitsEvaluationResolver(this.dummyClient, LISTING, LLM_TYPE, Country.WORLD);

    @Test
    void accept_llmFamilyWithLLMProfile_returnsTrue()
    {
        assertTrue(this.resolver.acceptProfile(new TestLLMProfile(ModelProviderId.of("mistralai"), "mistral-large", FRANCE)));
    }

    @Test
    void accept_llmFamilyWithPlainProfile_returnsFalse()
    {
        assertFalse(this.resolver.acceptProfile(new Profile() {}));
    }

    @Test
    void accept_llmFamilyWithNullProfile_returnsFalse()
    {
        assertFalse(this.resolver.acceptProfile(null));
    }

    @Test
    void resolve_multiServiceActivity_calculatesSharesAndAggregatesFootprint() throws Exception
    {
        TestLLMProfile profile = new TestLLMProfile(ModelProviderId.of("mistralai"), "group-profile", FRANCE);
        Asset asset = testAsset(LLM_TYPE, profile);

        LLMServiceActivity s1 = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);
        LLMServiceActivity s2 = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 3000L), 30.0, Money.NONE);

        TimeRange range = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));
        LLMActivityData activity = new LLMActivityData(
            ActivityRegime.MODELED,
            range,
            Map.of("mistral-large", s1, "gpt-4o", s2)
        );

        AssetEvaluation evaluation = this.resolver.resolve(asset.identity(), asset.profile(), asset.settings(), activity);
        assertInstanceOf(AssetImpact.class, evaluation);

        AssetImpact impact = (AssetImpact) evaluation;
        assertEquals("env", impact.assetIdentity().environmentId());
        assertEquals("asset", impact.assetIdentity().id());
        assertEquals(2, impact.serviceImpacts().size());

        // Check shares (1000 / 4000 = 0.25, 3000 / 4000 = 0.75)
        LLMImpact impact1 = impact.serviceImpacts().stream()
            .filter(si -> si.serviceId().equals("mistral-large"))
            .map(LLMImpact.class::cast)
            .findFirst()
            .orElseThrow();
        assertEquals(ModelProviderId.of("mistralai"), impact1.provider());
        assertEquals(ModelId.of("mistral-large"), impact1.model());

        LLMImpact impact2 = impact.serviceImpacts().stream()
            .filter(si -> si.serviceId().equals("gpt-4o"))
            .map(LLMImpact.class::cast)
            .findFirst()
            .orElseThrow();
        assertEquals(ModelProviderId.of("openai"), impact2.provider());
        assertEquals(ModelId.of("gpt-4o"), impact2.model());

        // Footprint total equals sum of service footprints
        float expectedGwp = (float) (impact1.footprint().gwp().totalValue() + impact2.footprint().gwp().totalValue());
        assertEquals(expectedGwp, impact.footprint().gwp().totalValue(), 1e-4);

        // Energy is the per-request use-phase estimate times the request count (100 tokens per request, 50 kWh)
        assertEquals(500f, impact1.footprint().energy().use().value(), 1e-4);
        assertEquals(1500f, impact2.footprint().energy().use().value(), 1e-4);
        assertEquals(0f, impact.footprint().energy().embedded().value(), 1e-4);
        assertEquals(2000f, impact.footprint().energy().use().value(), 1e-4);
        assertEquals("kWh", impact.footprint().energy().unit());
    }

    /** Ecologits prices output tokens, so a service whose source measured none is left out. */
    @Test
    void resolve_aServiceWithoutOutputTokens_isLeftOutWithAWarning() throws Exception
    {
        Asset asset = testAsset(LLM_TYPE, new TestLLMProfile(ModelProviderId.of("mistralai"), "mistral-large", FRANCE));
        LLMServiceActivity service = new LLMServiceActivity(ModelProviderId.of("mistralai"), ModelId.of("mistral-large"), FRANCE, TokenUsage.of(INPUT, 1000L), 10.0, Money.NONE);
        TimeRange range = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));

        AssetImpact impact = (AssetImpact) this.resolver.resolve(asset.identity(), asset.profile(), asset.settings(), new LLMActivityData(ActivityRegime.MEASURED, range, Map.of("mistral-large", service)));

        assertTrue(impact.serviceImpacts().isEmpty());
        assertEquals(List.of("Ecologits needs output tokens, and none are measured: service mistral-large is left out of the impact"), impact.warnings());
    }

    /** The Anthropic source writes its models in its own vocabulary: Ecologits is sent the term it lists under their key */
    @Test
    void resolve_termsOfAnotherVocabulary_sendsTheirKeys() throws Exception
    {
        List<EcologitsEstimationRequest> requests = new ArrayList<>();
        EcologitsEvaluationResolver capturing = new EcologitsEvaluationResolver(estimating(req -> {
            requests.add(req);
            return dummyResponse(req.outputTokenCount());
        }), LISTING, LLM_TYPE, Country.WORLD);

        LLMServiceActivity service = new LLMServiceActivity(ModelProviderId.of("anthropic"), ModelId.of("anthropic:claude-sonnet-4-5"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);
        capturing.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of("claude-sonnet-4-5", service)));

        assertEquals(1, requests.size());
        assertEquals(EcologitsEstimationRequest.Provider.anthropic, requests.getFirst().provider());
        assertEquals("claude-sonnet-4-5", requests.getFirst().modelName());
    }

    /** Ecologits lists open models under huggingface_hub, whoever serves them: its entry says so */
    @Test
    void resolve_aTranslatedModel_isEstimatedUnderTheProviderListingIt() throws Exception
    {
        List<EcologitsEstimationRequest> requests = new ArrayList<>();
        TermEntry listed = listed("meta-llama/Meta-Llama-3.1-8B-Instruct", "huggingface_hub");
        TermResolver translating = (term, target) -> term.value().equals("openrouter:meta-llama/llama-3.1-8b-instruct")
            ? Optional.of(new TermResolution(listed, Match.TRANSLATED))
            : TermResolver.DIRECT.resolve(term, target);
        EcologitsEvaluationResolver capturing = new EcologitsEvaluationResolver(estimating(req -> {
            requests.add(req);
            return dummyResponse(req.outputTokenCount());
        }), translating, LLM_TYPE, Country.WORLD);

        LLMServiceActivity service = new LLMServiceActivity(ModelProviderId.of("openrouter:meta-llama"), ModelId.of("openrouter:meta-llama/llama-3.1-8b-instruct"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);
        AssetImpact impact = (AssetImpact) capturing.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of("llama", service)));

        assertEquals(List.of("llama"), impact.serviceImpacts().stream().map(ServiceImpact::serviceId).toList());
        assertEquals(EcologitsEstimationRequest.Provider.huggingface_hub, requests.getFirst().provider());
        assertEquals("meta-llama/Meta-Llama-3.1-8B-Instruct", requests.getFirst().modelName());
    }

    /** A quantized copy computes otherwise than its model; a snapshot runs the model's weights */
    @Test
    void resolve_anApproximation_takesTheModelOnlyForTheSameWeights() throws Exception
    {
        List<EcologitsEstimationRequest> requests = new ArrayList<>();
        EcologitsEvaluationResolver capturing = new EcologitsEvaluationResolver(estimating(req -> {
            requests.add(req);
            return dummyResponse(req.outputTokenCount());
        }), new TermResolver()
        {
            @Override
            public Optional<TermResolution> resolve(Term term, Vocabulary target)
            {
                return switch (term.value())
                {
                    case "hf:Qwen/Qwen3-32B-AWQ" -> Optional.of(TermResolution.approximated(listed("Qwen/Qwen3-32B", "huggingface_hub"), VariantRelation.QUANTIZED));
                    case "wombat:claude-sonnet-4-5" -> Optional.of(TermResolution.approximated(listed("claude-sonnet-4-5-20250929", "anthropic"), VariantRelation.SNAPSHOT));
                    default -> TermResolver.DIRECT.resolve(term, target);
                };
            }

            @Override
            public Optional<TermEntry> entry(Term term)
            {
                return term.value().equals("ecologits:Qwen/Qwen3-32B-AWQ") ? Optional.of(listed("Qwen/Qwen3-32B-AWQ", "huggingface_hub")) : Optional.empty();
            }
        }, LLM_TYPE, Country.WORLD);

        capturing.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(
            "awq", new LLMServiceActivity(ModelProviderId.of("huggingface_hub"), ModelId.of("hf:Qwen/Qwen3-32B-AWQ"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE)
        )));
        capturing.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of(
            "sonnet", new LLMServiceActivity(ModelProviderId.of("anthropic"), ModelId.of("claude-sonnet-4-5"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE)
        )));

        assertEquals(List.of("Qwen/Qwen3-32B-AWQ", "claude-sonnet-4-5-20250929"), requests.stream().map(EcologitsEstimationRequest::modelName).toList());
    }

    @Test
    void resolve_aModelEcologitsDoesNotList_leavesTheServiceOutWithAWarning() throws Exception
    {
        LLMServiceActivity unknown = new LLMServiceActivity(ModelProviderId.of("meta-llama"), ModelId.of("Llama-3.1-8B"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);
        LLMServiceActivity known = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 3000L), 30.0, Money.NONE);

        AssetImpact impact = (AssetImpact) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of("llama", unknown, "gpt-4o", known)));

        assertEquals(List.of("gpt-4o"), impact.serviceImpacts().stream().map(ServiceImpact::serviceId).toList());
        assertEquals(List.of("Ecologits does not list model wombat:Llama-3.1-8B: service llama is left out of the impact"), impact.warnings());
    }

    /** Ecologits' entry names the provider to estimate under: the service needs none */
    @Test
    void resolve_aServiceWithoutProvider_isEstimated() throws Exception
    {
        LLMServiceActivity service = new LLMServiceActivity(null, ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);

        AssetImpact impact = (AssetImpact) this.resolver.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of("gpt-4o", service)));

        assertEquals(List.of("gpt-4o"), impact.serviceImpacts().stream().map(ServiceImpact::serviceId).toList());
        assertTrue(impact.warnings().isEmpty());
    }

    @Test
    void resolve_modelWithoutEstimation_leavesTheServiceOutWithAWarning() throws Exception
    {
        EcologitsEvaluationResolver unknownModel = new EcologitsEvaluationResolver(
            estimating(req -> req.modelName().equals("gpt-4o") ? dummyResponse(req.outputTokenCount()) : new EcologitsEstimationResponse(null)),
            LISTING,
            LLM_TYPE,
            Country.WORLD
        );
        LLMServiceActivity unknown = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-0"), FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);
        LLMServiceActivity known = new LLMServiceActivity(ModelProviderId.of("openai"), ModelId.of("gpt-4o"), FRANCE, TokenUsage.of(OUTPUT, 3000L), 30.0, Money.NONE);

        AssetImpact impact = (AssetImpact) unknownModel.resolve(asset().identity(), asset().profile(), asset().settings(), activity(Map.of("gpt-0", unknown, "gpt-4o", known)));

        assertEquals(List.of("gpt-4o"), impact.serviceImpacts().stream().map(ServiceImpact::serviceId).toList());
        assertEquals(List.of("Ecologits has no estimation for model wombat:gpt-0 of provider openai: service gpt-0 is left out of the impact"), impact.warnings());
    }

    /** ISO 3166 has no code for the world, Ecologits names its electricity mix WOR. */
    @Test
    void resolve_worldLocation_requestsTheWorldElectricityMix() throws Exception
    {
        List<EcologitsEstimationRequest> requests = new ArrayList<>();
        EcologitsEvaluationResolver capturing = new EcologitsEvaluationResolver(estimating(req -> {
            requests.add(req);
            return dummyResponse(req.outputTokenCount());
        }), LISTING, LLM_TYPE, Country.WORLD);

        Asset asset = testAsset(LLM_TYPE, new TestLLMProfile(ModelProviderId.of("google_genai"), "gemini-2.5-pro", Country.WORLD));
        LLMServiceActivity service = new LLMServiceActivity(ModelProviderId.of("google_genai"), ModelId.of("gemini-2.5-pro"), Country.WORLD, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);
        TimeRange range = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));
        capturing.resolve(asset.identity(), asset.profile(), asset.settings(), new LLMActivityData(ActivityRegime.MEASURED, range, Map.of("gemini-2.5-pro", service)));

        assertEquals(List.of("WOR"), requests.stream().map(EcologitsEstimationRequest::electricityMixZone).toList());
    }

    @Test
    void resolve_worldLocation_assumesTheDefaultLocation() throws Exception
    {
        List<EcologitsEstimationRequest> requests = new ArrayList<>();
        EcologitsEvaluationResolver capturing = new EcologitsEvaluationResolver(estimating(req -> {
            requests.add(req);
            return dummyResponse(req.outputTokenCount());
        }), LISTING, LLM_TYPE, Country.EUROPE);

        Asset asset = testAsset(LLM_TYPE, new TestLLMProfile(ModelProviderId.of("google_genai"), "gemini-2.5-pro", Country.WORLD));
        LLMServiceActivity service = new LLMServiceActivity(ModelProviderId.of("google_genai"), ModelId.of("gemini-2.5-pro"), Country.WORLD, TokenUsage.of(OUTPUT, 1000L), 10.0, Money.NONE);
        TimeRange range = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));
        AssetImpact impact = (AssetImpact) capturing.resolve(asset.identity(), asset.profile(), asset.settings(), new LLMActivityData(ActivityRegime.MEASURED, range, Map.of("gemini-2.5-pro", service)));

        assertEquals(List.of("EEE"), requests.stream().map(EcologitsEstimationRequest::electricityMixZone).toList());
        assertEquals(List.of("Service gemini-2.5-pro is located in the world: the module's default location, EEE, is assumed"), impact.warnings());
    }

    /** A client estimating with {@code estimate}, for a resolver which lists no models */
    private static EcologitsClient estimating(Function<EcologitsEstimationRequest, EcologitsEstimationResponse> estimate)
    {
        return new EcologitsClient()
        {
            @Override
            public EcologitsEstimationResponse estimate(EcologitsEstimationRequest request)
            {
                return estimate.apply(request);
            }

            @Override
            public EcologitsModelsResponse models(String provider)
            {
                throw new UnsupportedOperationException("the resolver lists no models");
            }
        };
    }

    private static EcologitsEstimationResponse dummyResponse(double value)
    {
        EcologitsEstimationResponse.Metric gwp = new EcologitsEstimationResponse.Metric("gwp", "GWP", EcologitsEstimationResponse.Metric.EcologitsRange.of(value), "kgCO2eq");
        EcologitsEstimationResponse.Metric pe = new EcologitsEstimationResponse.Metric("pe", "PE", EcologitsEstimationResponse.Metric.EcologitsRange.of(value * 2), "MJ");
        EcologitsEstimationResponse.Metric adpe = new EcologitsEstimationResponse.Metric("adpe", "ADPe", EcologitsEstimationResponse.Metric.EcologitsRange.of(value * 0.1), "kgSbeq");
        EcologitsEstimationResponse.Metric energy = new EcologitsEstimationResponse.Metric("energy", "Energy", EcologitsEstimationResponse.Metric.EcologitsRange.of(value * 0.5), "kWh");
        EcologitsEstimationResponse.Impacts impacts = new EcologitsEstimationResponse.Impacts(
            energy, gwp, adpe, pe, null, null, null
        );
        return new EcologitsEstimationResponse(impacts);
    }

    /** A resolver fed with what Ecologits lists */
    private static TermResolver listing(TermEntry... entries)
    {
        return new InMemoryTermResolver().feed(List.of(new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return EcologitsModule.VOCABULARY;
            }

            @Override
            public List<TermEntry> entries()
            {
                return List.of(entries);
            }
        }));
    }

    /** A model Ecologits lists under {@code provider} */
    private static TermEntry listed(String key, String provider)
    {
        return new TermEntry(ModelId.of(EcologitsModule.VOCABULARY, key), null, Map.of(EcologitsReferential.PROVIDER_KEY, term(ModelProviderId.of("ecologits:" + provider))));
    }

    private static Asset asset()
    {
        return testAsset(LLM_TYPE, new TestLLMProfile(ModelProviderId.of("openai"), "group-profile", FRANCE));
    }

    private static LLMActivityData activity(Map<String, LLMServiceActivity> services)
    {
        return new LLMActivityData(ActivityRegime.MEASURED, new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000)), services);
    }

    private record TestLLMProfile(ModelProviderId provider, String model, Country location) implements LLMProfile
    {
    }

    private static Asset testAsset(AssetType type, Profile profile)
    {
        return Asset.of(AssetIdentity.of("asset", "env", type), type, profile, Settings.NONE);
    }
}
