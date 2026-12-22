package tech.illuin.wombat.core.evaluation;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.evaluation.cost.commons.AssetCost;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.evaluation.impact.commons.Footprint;
import tech.illuin.wombat.core.evaluation.impact.commons.ImpactProvider;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AssetEvaluationTest
{
    private final ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();

    private static final AssetIdentity IDENTITY = AssetIdentity.of("chatbot", "prod", "tech.illuin.wombat-module.llm-static");

    @Test
    void type_isSerialized_soThatAnImpactIsToldFromACost()
    {
        JsonNode impact = this.objectMapper.valueToTree(new AssetImpact(IDENTITY, Footprint.sum(List.of()), List.of(), ImpactProvider.ECOLOGITS, null));
        JsonNode cost = this.objectMapper.valueToTree(new AssetCost(IDENTITY, Money.of(12.5, "EUR"), List.of(), null));

        assertEquals("IMPACT", impact.get("type").asString());
        assertEquals("COST", cost.get("type").asString());
        assertEquals(12.5, cost.get("cost").get("EUR").asDouble());
    }

    @Test
    void type_isIgnored_whenReadBack() throws Exception
    {
        AssetCost cost = new AssetCost(IDENTITY, Money.of(12.5, "EUR"), List.of(), null);

        assertEquals(cost, this.objectMapper.readValue(this.objectMapper.writeValueAsString(cost), AssetCost.class));
    }

    @Test
    void warnings_areServedForAnImpactAndACost_noneByDefault() throws Exception
    {
        AssetCost warned = new AssetCost(IDENTITY, null, List.of(), null, List.of("Service a is left out of the cost"));
        AssetImpact impact = new AssetImpact(IDENTITY, Footprint.sum(List.of()), List.of(), ImpactProvider.ECOLOGITS, null);

        assertEquals(List.of(), new AssetCost(IDENTITY, null, List.of(), null).warnings());
        assertEquals(Money.NONE, new AssetCost(IDENTITY, null, List.of(), null).cost());
        assertEquals(List.of(), impact.warnings());
        assertEquals("Service a is left out of the cost", this.objectMapper.valueToTree(warned).get("warnings").get(0).asString());
        assertEquals(warned, this.objectMapper.readValue(this.objectMapper.writeValueAsString(warned), AssetCost.class));
    }
}
