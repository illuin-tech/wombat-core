package tech.illuin.wombat.module.llm_openai.connector;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.module.llm_openai.LLMOpenAISettings;

import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient.COMPLETIONS;
import static tech.illuin.wombat.module.llm_openai.connector.OpenAIUsageClient.EMBEDDINGS;

class OpenAIClientConfigTest
{
    @Test
    void sendsBearerAdminKeyAndOrganizationUsageFilters()
    {
        AtomicReference<Request> captured = new AtomicReference<>();
        feign.Client http = (request, options) -> {
            captured.set(request);
            return Response.builder()
                .request(request)
                .status(200)
                .headers(Map.of())
                .body("""
                    {"data":[{"start_time":1790812800,"end_time":1790816400,"results":[
                      {"model":"gpt-4o","input_tokens":1000,"input_cached_tokens":800,"output_tokens":500,"num_model_requests":4}
                    ]}],"has_more":false,"next_page":null}
                    """, StandardCharsets.UTF_8)
                .build();
        };
        LLMOpenAISettings settings = new LLMOpenAISettings(null, null, SecretKey.of("OPENAI_ADMIN_KEY"));
        EnvironmentSecretResolver secrets = new EnvironmentSecretResolver(
            Map.of(EnvironmentSecretResolver.PREFIX + "OPENAI_ADMIN_KEY", "sk-admin-test")::get
        );
        OpenAIUsageClient client = OpenAIClientConfig.create(settings, secrets, http);

        var report = client.usage(
            COMPLETIONS, 1790812800L, 1790816400L, "1h", 168,
            List.of("gpt-4o", "gpt-4o-mini"), List.of("proj_1"), List.of("key_1"), null
        );

        Request request = captured.get();
        String url = URLDecoder.decode(request.url(), StandardCharsets.UTF_8);
        assertTrue(url.startsWith("https://api.openai.com/v1/organization/usage/completions?"), url);
        assertTrue(url.contains("start_time=1790812800"), url);
        assertTrue(url.contains("end_time=1790816400"), url);
        assertTrue(url.contains("group_by[]=model"), url);
        assertTrue(url.contains("models[]=gpt-4o&models[]=gpt-4o-mini"), url);
        assertTrue(url.contains("project_ids[]=proj_1"), url);
        assertTrue(url.contains("api_key_ids[]=key_1"), url);
        assertFalse(url.contains("page="), url);
        assertEquals(List.of("Bearer sk-admin-test"), List.copyOf(request.headers().get("Authorization")));
        assertEquals(1000, report.data().getFirst().results().getFirst().inputTokens());
        assertEquals(800, report.data().getFirst().results().getFirst().inputCachedTokens());
        assertEquals(500, report.data().getFirst().results().getFirst().outputTokens());
        assertEquals(4, report.data().getFirst().results().getFirst().modelRequests());
    }

    @Test
    void sendsTheAdminKeyAsItIsOnEachRequest()
    {
        AtomicReference<Request> captured = new AtomicReference<>();
        feign.Client http = (request, options) -> {
            captured.set(request);
            return Response.builder().request(request).status(200).headers(Map.of()).body("{\"data\":[]}", StandardCharsets.UTF_8).build();
        };
        Map<String, String> environment = new HashMap<>(Map.of(EnvironmentSecretResolver.PREFIX + "OPENAI_ADMIN_KEY", "sk-admin-first"));
        OpenAIUsageClient client = OpenAIClientConfig.create(
            new LLMOpenAISettings(null, null, SecretKey.of("OPENAI_ADMIN_KEY")), new EnvironmentSecretResolver(environment::get), http
        );

        client.usage(COMPLETIONS, 0L, 3600L, "1h", 168, null, null, null, null);
        assertEquals(List.of("Bearer sk-admin-first"), List.copyOf(captured.get().headers().get("Authorization")));

        environment.put(EnvironmentSecretResolver.PREFIX + "OPENAI_ADMIN_KEY", "sk-admin-second");
        client.usage(COMPLETIONS, 0L, 3600L, "1h", 168, null, null, null, null);
        assertEquals(List.of("Bearer sk-admin-second"), List.copyOf(captured.get().headers().get("Authorization")));
    }

    @Test
    void readsEmbeddingsFromTheirOwnReport()
    {
        AtomicReference<Request> captured = new AtomicReference<>();
        feign.Client http = (request, options) -> {
            captured.set(request);
            return Response.builder().request(request).status(200).headers(Map.of()).body("""
                {"data":[{"start_time":0,"end_time":3600,"results":[
                  {"model":"text-embedding-ada-002-v2","input_tokens":20,"num_model_requests":2}
                ]}],"has_more":false,"next_page":null}
                """, StandardCharsets.UTF_8).build();
        };
        OpenAIUsageClient client = OpenAIClientConfig.create(
            new LLMOpenAISettings(null, null, SecretKey.of("OPENAI_ADMIN_KEY")),
            new EnvironmentSecretResolver(Map.of(EnvironmentSecretResolver.PREFIX + "OPENAI_ADMIN_KEY", "sk-admin-test")::get),
            http
        );

        var result = client.usage(EMBEDDINGS, 0L, 3600L, "1h", 168, null, null, null, null).data().getFirst().results().getFirst();

        assertTrue(captured.get().url().startsWith("https://api.openai.com/v1/organization/usage/embeddings?"), captured.get().url());
        assertEquals(20, result.inputTokens());
        assertNull(result.inputCachedTokens());
        assertNull(result.outputTokens());
    }
}
