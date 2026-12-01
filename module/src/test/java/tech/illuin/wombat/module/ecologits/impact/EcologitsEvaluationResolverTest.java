package tech.illuin.wombat.module.ecologits.impact;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.LLMProfile;
import tech.illuin.wombat.core.asset.profile.LLMProvider;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClient;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationRequest;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse;
import tech.illuin.wombat.core.evaluation.AssetEvaluation;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMImpact;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class EcologitsEvaluationResolverTest
{
    private static final AssetType LLM_TYPE = AssetType.of("tech.test", "llm", ActivityRegime.MODELED, ServiceFamily.LLM);

    private final EcologitsClient dummyClient = req -> dummyResponse(req.outputTokenCount());
    private final EcologitsEvaluationResolver resolver = new EcologitsEvaluationResolver(this.dummyClient);

    @Test
    void accept_llmFamilyWithLLMProfile_returnsTrue()
    {
        assertTrue(this.resolver.accept(new TestAsset(LLM_TYPE, new TestLLMProfile(LLMProvider.mistralai, "mistral-large", FRANCE))));
    }

    @Test
    void accept_llmFamilyWithPlainProfile_returnsFalse()
    {
        assertFalse(this.resolver.accept(new TestAsset(LLM_TYPE, new AssetProfile() {})));
    }

    @Test
    void accept_llmFamilyWithNullProfile_returnsFalse()
    {
        assertFalse(this.resolver.accept(new TestAsset(LLM_TYPE, null)));
    }

    @Test
    void resolve_multiServiceActivity_calculatesSharesAndAggregatesFootprint() throws Exception
    {
        TestLLMProfile profile = new TestLLMProfile(LLMProvider.mistralai, "group-profile", FRANCE);
        TestAsset asset = new TestAsset(LLM_TYPE, profile);

        LLMServiceActivity s1 = new LLMServiceActivity(LLMProvider.mistralai, "mistral-large", FRANCE, TokenUsage.of(OUTPUT, 1000L), 10.0);
        LLMServiceActivity s2 = new LLMServiceActivity(LLMProvider.openai, "gpt-4o", FRANCE, TokenUsage.of(OUTPUT, 3000L), 30.0);

        TimeRange range = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));
        LLMActivityData activity = new LLMActivityData(
            ActivityRegime.MODELED,
            Set.of("mistral-large", "gpt-4o"),
            range,
            Map.of("mistral-large", s1, "gpt-4o", s2)
        );

        AssetEvaluation evaluation = this.resolver.resolve(asset, activity);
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
        assertEquals(LLMProvider.mistralai, impact1.provider());
        assertEquals("mistral-large", impact1.model());

        LLMImpact impact2 = impact.serviceImpacts().stream()
            .filter(si -> si.serviceId().equals("gpt-4o"))
            .map(LLMImpact.class::cast)
            .findFirst()
            .orElseThrow();
        assertEquals(LLMProvider.openai, impact2.provider());
        assertEquals("gpt-4o", impact2.model());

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
    void resolve_skipsAServiceWithoutOutputTokens() throws Exception
    {
        TestAsset asset = new TestAsset(LLM_TYPE, new TestLLMProfile(LLMProvider.mistralai, "mistral-large", FRANCE));
        LLMServiceActivity service = new LLMServiceActivity(LLMProvider.mistralai, "mistral-large", FRANCE, TokenUsage.of(INPUT, 1000L), 10.0);
        TimeRange range = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));

        AssetImpact impact = (AssetImpact) this.resolver.resolve(asset, new LLMActivityData(ActivityRegime.MEASURED, Set.of("mistral-large"), range, Map.of("mistral-large", service)));

        assertTrue(impact.serviceImpacts().isEmpty());
    }

    /** ISO 3166 has no code for the world, Ecologits names its electricity mix WOR. */
    @Test
    void resolve_worldLocation_requestsTheWorldElectricityMix() throws Exception
    {
        List<EcologitsEstimationRequest> requests = new ArrayList<>();
        EcologitsEvaluationResolver capturing = new EcologitsEvaluationResolver(req -> {
            requests.add(req);
            return dummyResponse(req.outputTokenCount());
        });

        TestAsset asset = new TestAsset(LLM_TYPE, new TestLLMProfile(LLMProvider.google_genai, "gemini-2.5-pro", Country.WORLD));
        LLMServiceActivity service = new LLMServiceActivity(LLMProvider.google_genai, "gemini-2.5-pro", Country.WORLD, TokenUsage.of(OUTPUT, 1000L), 10.0);
        TimeRange range = new TimeRange(Instant.ofEpochMilli(0), Instant.ofEpochMilli(1000));
        capturing.resolve(asset, new LLMActivityData(ActivityRegime.MEASURED, Set.of("gemini-2.5-pro"), range, Map.of("gemini-2.5-pro", service)));

        assertEquals(List.of("WOR"), requests.stream().map(EcologitsEstimationRequest::electricityMixZone).toList());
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

    private record TestLLMProfile(LLMProvider provider, String model, Country location) implements LLMProfile
    {
    }

    private record TestAsset(AssetType type, AssetProfile profile) implements Asset
    {
        @Override
        public AssetIdentity identity()
        {
            return AssetIdentity.of("asset", "env", this.type());
        }
    }
}
