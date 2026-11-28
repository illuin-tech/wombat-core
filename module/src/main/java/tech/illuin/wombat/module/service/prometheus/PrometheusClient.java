package tech.illuin.wombat.module.service.prometheus;

import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

public interface PrometheusClient
{
    @RequestLine("GET /api/v1/query?query={query}")
    PrometheusQueryResponse query(@Param("query") String query);
}
