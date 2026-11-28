package tech.illuin.wombat.module.service.prometheus;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrometheusVectorsTest
{
    @Test
    void results_areEmptyForAMissingOrEmptyAnswer()
    {
        assertTrue(PrometheusVectors.results(null).isEmpty());
        assertTrue(PrometheusVectors.results(new PrometheusQueryResponse("success", null)).isEmpty());
        assertTrue(PrometheusVectors.results(new PrometheusQueryResponse("success", new PrometheusQueryResponse.Data("vector", null))).isEmpty());
    }

    @Test
    void label_isEmptyWhenTheSeriesLacksIt()
    {
        PrometheusQueryResponse.Result result = new PrometheusQueryResponse.Result(JsonNodeFactory.instance.objectNode().put("node", "n1"), List.of());

        assertEquals("n1", PrometheusVectors.label(result, "node"));
        assertEquals("", PrometheusVectors.label(result, "zone"));
    }

    @Test
    void sample_isEmptyWhenMissingOrNotANumber()
    {
        assertEquals(Optional.of(12.5), PrometheusVectors.sample(result("12.5")));
        assertEquals(Optional.empty(), PrometheusVectors.sample(result("NaN-ish")));
        assertEquals(Optional.empty(), PrometheusVectors.sample(new PrometheusQueryResponse.Result(null, List.of(new TextNode("1")))));
    }

    @Test
    void matchers_joinTheSetOnes()
    {
        assertEquals("zone=~\"package\", cluster=\"paris\"", PrometheusVectors.matchers("zone=~\"package\"", null, " ", "cluster=\"paris\""));
        assertEquals("", PrometheusVectors.matchers((String) null));
    }

    private static PrometheusQueryResponse.Result result(String value)
    {
        return new PrometheusQueryResponse.Result(null, List.of(new TextNode("1764331200"), new TextNode(value)));
    }
}
