package tech.illuin.wombat.module.llm_openrouter.connector;

import feign.Headers;
import feign.RequestLine;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsQuery;
import tech.illuin.wombat.module.llm_openrouter.connector.model.AnalyticsResponse;
import tech.illuin.wombat.module.llm_openrouter.connector.model.ModelsResponse;

public interface OpenRouterClient
{
    /**
     * Needs a management key; an inference key gets a 403.
     */
    @RequestLine("POST /v1/analytics/query")
    @Headers("Content-Type: application/json")
    AnalyticsResponse query(AnalyticsQuery query);

    /**
     * Public, needs no key.
     */
    @RequestLine("GET /v1/models")
    ModelsResponse models();
}
