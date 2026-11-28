package tech.illuin.wombat.module.service.prometheus;

import com.fasterxml.jackson.databind.JsonNode;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Reads the instant vectors Prometheus answers queries with.
 */
public final class PrometheusVectors
{
    private PrometheusVectors() {}

    /**
     * @return the series of {@code response}, empty when the query matched none
     */
    public static List<PrometheusQueryResponse.Result> results(PrometheusQueryResponse response)
    {
        if (response == null || response.data() == null || response.data().result() == null)
            return List.of();
        return response.data().result();
    }

    /**
     * @return the value of label {@code name}, an empty string when the series lacks it, as in PromQL
     */
    public static String label(PrometheusQueryResponse.Result result, String name)
    {
        return result.metric() == null ? "" : result.metric().path(name).asText("");
    }

    /**
     * @return the sample of the series, empty when it is missing or not a number
     */
    public static Optional<Double> sample(PrometheusQueryResponse.Result result)
    {
        List<JsonNode> value = result.value();
        if (value == null || value.size() < 2 || value.get(1) == null)
            return Optional.empty();
        try {
            return Optional.of(Double.parseDouble(value.get(1).asText()));
        }
        catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /**
     * @return {@code matchers} that are set, joined to go between the braces of a series selector
     */
    public static String matchers(String... matchers)
    {
        return String.join(", ", Arrays.stream(matchers).filter(matcher -> matcher != null && !matcher.isBlank()).toList());
    }
}
