package tech.illuin.wombat.module.llm_openai.connector;

import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.module.llm_openai.connector.model.OpenAIUsageReport;

import java.util.Collection;

public interface OpenAIUsageClient
{
    /**
     * Queries organization completion usage, grouped by model. Collection filters are expanded into repeated query
     * parameters, and {@code null} arguments are omitted.
     */
    @RequestLine(
        "GET /v1/organization/usage/completions" +
        "?start_time={startTime}" +
        "&end_time={endTime}" +
        "&bucket_width={bucketWidth}" +
        "&limit={limit}" +
        "&group_by[]=model" +
        "&models[]={models}" +
        "&project_ids[]={projectIds}" +
        "&api_key_ids[]={apiKeyIds}" +
        "&page={page}"
    )
    OpenAIUsageReport usage(
        @Param("startTime") long startTime,
        @Param("endTime") long endTime,
        @Param("bucketWidth") String bucketWidth,
        @Param("limit") int limit,
        @Param("models") Collection<String> models,
        @Param("projectIds") Collection<String> projectIds,
        @Param("apiKeyIds") Collection<String> apiKeyIds,
        @Param("page") String page
    );
}
