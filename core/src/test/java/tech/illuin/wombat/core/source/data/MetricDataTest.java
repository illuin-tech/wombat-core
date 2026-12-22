package tech.illuin.wombat.core.source.data;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.exc.ValueInstantiationException;
import tools.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class MetricDataTest
{
    /* As the app reads metric data, with Jackson 2's defaults: a missing primitive is a default value, not an error */
    private static final ObjectMapper MAPPER = JsonMapper.builderWithJackson2Defaults().build();

    private static final KubernetesData KUBERNETES = new KubernetesData("api", "cluster", "namespace", "pod", 100.0, 2048.0);
    private static final LLMData LLM = new LLMData("chat", ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), Country.ofCode("FRA").orElseThrow(), TokenUsage.of(INPUT, 4000).with(OUTPUT, 120), 1L, Money.NONE);

    @Test
    void metricData_isTaggedWithItsFamily()
    {
        JsonNode kubernetes = MAPPER.valueToTree(KUBERNETES);

        assertEquals("KUBERNETES_CONTAINER", kubernetes.get("family").asString());
        assertEquals("LLM", MAPPER.<JsonNode>valueToTree(LLM).get("family").asString());
        assertFalse(kubernetes.has("serviceFamily"));
    }

    @Test
    void metricData_roundTripsToItsVariant() throws Exception
    {
        for (MetricData data : List.of(KUBERNETES, LLM))
            assertEquals(data, MAPPER.readValue(MAPPER.writeValueAsString(data), MetricData.class));
    }

    @Test
    void familyNames_matchTheServiceFamilyOfEachVariant()
    {
        for (JsonSubTypes.Type type : MetricData.class.getAnnotation(JsonSubTypes.class).value())
        {
            MetricData sample = List.of(KUBERNETES, LLM).stream().filter(type.value()::isInstance).findFirst().orElseThrow();
            assertEquals(sample.serviceFamily().name(), type.name());
        }
    }

    @Test
    void metricData_deserializesDirectlyToItsConcreteType() throws Exception
    {
        assertEquals(KUBERNETES, MAPPER.readValue(MAPPER.writeValueAsString(KUBERNETES), KubernetesData.class));
        assertEquals(LLM, MAPPER.readValue(MAPPER.writeValueAsString(LLM), LLMData.class));
    }

    /* The app persists this JSON: a source that measures no power must keep writing the same payload */
    @Test
    void kubernetesData_writesThePowerOnlyWhenMeasured() throws Exception
    {
        KubernetesData measured = new KubernetesData("api", "cluster", "namespace", "pod", 100.0, 0.0, PowerDraw.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 12.5)), Money.NONE);

        assertFalse(MAPPER.<JsonNode>valueToTree(KUBERNETES).has("power"));
        assertEquals(12.5, MAPPER.<JsonNode>valueToTree(measured).get("power").get(0).get("watts").asDouble());
        assertEquals(measured, MAPPER.readValue(MAPPER.writeValueAsString(measured), MetricData.class));
    }

    /* The app persists this JSON: a source that reports no spend must keep writing the same payload */
    @Test
    void llmData_writesTheSpendOnlyWhenReported_aZeroBeingOne() throws Exception
    {
        LLMData free = new LLMData("chat", LLM.provider(), LLM.model(), LLM.location(), LLM.tokens(), 1L, Money.of(0, "USD"));

        assertFalse(MAPPER.<JsonNode>valueToTree(LLM).has("spend"));
        assertEquals(0.0, MAPPER.<JsonNode>valueToTree(free).get("spend").get("USD").asDouble());
        assertEquals(free, MAPPER.readValue(MAPPER.writeValueAsString(free), MetricData.class));
        assertEquals(Money.NONE, MAPPER.readValue(MAPPER.writeValueAsString(LLM), LLMData.class).spend());
    }

    @Test
    void kubernetesData_writesTheSpendOnlyWhenReported() throws Exception
    {
        KubernetesData billed = new KubernetesData("api", "cluster", "namespace", "pod", 100.0, 0.0, PowerDraw.NONE, Money.of(0.12, "EUR"));

        assertFalse(MAPPER.<JsonNode>valueToTree(KUBERNETES).has("spend"));
        assertEquals(billed, MAPPER.readValue(MAPPER.writeValueAsString(billed), MetricData.class));
    }

    @Test
    void metricData_deserializesLegacyPayloadWithoutFamilyToConcreteType() throws Exception
    {
        for (MetricData data : List.of(KUBERNETES, LLM))
        {
            ObjectNode tree = MAPPER.valueToTree(data);
            tree.remove("family");

            assertEquals(data, MAPPER.readValue(tree.toString(), data.getClass()));
        }
    }

    @Test
    void metricData_rejectsPolymorphicDeserializationWithoutFamily()
    {
        for (MetricData data : List.of(KUBERNETES, LLM))
        {
            ObjectNode tree = MAPPER.valueToTree(data);
            tree.remove("family");
            String untaggedJson = tree.toString();

            assertThrows(InvalidTypeIdException.class, () -> MAPPER.readValue(untaggedJson, MetricData.class));
        }
    }

    @Test
    void metricData_rejectsUnknownOrMismatchedFamily() throws Exception
    {
        String unknownFamily = """
            {"family":"UNKNOWN","serviceId":"api"}
            """;

        assertThrows(InvalidTypeIdException.class, () -> MAPPER.readValue(unknownFamily, MetricData.class));
        assertThrows(ValueInstantiationException.class, () -> MAPPER.readValue(unknownFamily, KubernetesData.class));
        assertThrows(ValueInstantiationException.class, () -> MAPPER.readValue(unknownFamily, LLMData.class));

        String llmJson = MAPPER.writeValueAsString(LLM);
        String k8sJson = MAPPER.writeValueAsString(KUBERNETES);

        assertThrows(InvalidTypeIdException.class, () -> MAPPER.readValue(llmJson, KubernetesData.class));
        assertThrows(InvalidTypeIdException.class, () -> MAPPER.readValue(k8sJson, LLMData.class));
    }
}
