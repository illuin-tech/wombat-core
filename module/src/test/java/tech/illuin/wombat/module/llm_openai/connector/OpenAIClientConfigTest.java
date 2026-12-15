package tech.illuin.wombat.module.llm_openai.connector;

import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIModule;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIAsset;
import tech.illuin.wombat.module.llm_openai.LLMOpenAIProfile;

import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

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
                      {"model":"gpt-4o","output_tokens":500,"num_model_requests":4}
                    ]}],"has_more":false,"next_page":null}
                    """, StandardCharsets.UTF_8)
                .build();
        };
        LLMOpenAIAsset asset = new LLMOpenAIAsset(
            AssetIdentity.of("openai", "prod", LLMOpenAIModule.TYPE), null, null, SecretKey.of("OPENAI_ADMIN_KEY"),
            new LLMOpenAIProfile(null, List.of("gpt-4o", "gpt-4o-mini"), List.of("proj_1"), List.of("key_1"))
        );
        EnvironmentSecretResolver secrets = new EnvironmentSecretResolver(
            Map.of(EnvironmentSecretResolver.PREFIX + "OPENAI_ADMIN_KEY", "sk-admin-test")::get
        );
        OpenAIUsageClient client = OpenAIClientConfig.create(asset, secrets, http);

        var report = client.usage(
            1790812800L, 1790816400L, "1h", 168,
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
        assertEquals(500, report.data().getFirst().results().getFirst().outputTokens());
        assertEquals(4, report.data().getFirst().results().getFirst().modelRequests());
    }
}
