package tech.illuin.wombat.module.llm_vertexai.connector;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.secret.EnvironmentSecretResolver;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAISettings;

import java.security.KeyPairGenerator;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GoogleClientConfigTest
{
    @Test
    void buildsAClientRelyingOnApplicationDefaultCredentials()
    {
        GoogleClient client = GoogleClientConfig.create(settings("g", null), secrets(Map.of()));

        assertNotNull(client);
    }

    @Test
    void buildsAClientFromAServiceAccountKeyReadFromTheDeclaredVariable() throws Exception
    {
        GoogleClient client = GoogleClientConfig.create(settings("g", "GOOGLE_SA_KEY"), secrets(Map.of(EnvironmentSecretResolver.PREFIX + "GOOGLE_SA_KEY", serviceAccountJson())));

        assertNotNull(client);
    }

    @Test
    void failsWhenTheServiceAccountVariableIsUnset()
    {
        SecretResolver secrets = secrets(Map.of());

        MissingSecretException e = assertThrows(MissingSecretException.class,
            () -> GoogleClientConfig.create(settings("g", "GOOGLE_SA_KEY"), secrets));

        assertEquals("GOOGLE_SA_KEY", e.key());
    }

    @Test
    void failsOnAMalformedServiceAccountKey()
    {
        SecretResolver secrets = secrets(Map.of(EnvironmentSecretResolver.PREFIX + "GOOGLE_SA_KEY", "not json"));

        assertThrows(IllegalStateException.class, () -> GoogleClientConfig.create(settings("g", "GOOGLE_SA_KEY"), secrets));
    }

    @Test
    void routesTokenRefreshAndMonitoringRequestsThroughTheProxy() throws Exception
    {
        List<String> requests = new CopyOnWriteArrayList<>();
        HttpServer proxy = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        proxy.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            exchange.getRequestBody().readAllBytes();
            String body = exchange.getRequestMethod().equals("POST")
                ? "{\"access_token\":\"proxy-test-token\",\"expires_in\":3600,\"token_type\":\"Bearer\"}"
                : "{\"timeSeries\":[]}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        proxy.start();
        try {
            ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
            var json = mapper.readTree(serviceAccountJson());
            ((tools.jackson.databind.node.ObjectNode) json).put("token_uri", "http://oauth.invalid/token");
            LLMVertexAISettings base = settings("g", "GOOGLE_SA_KEY");
            LLMVertexAISettings proxied = new LLMVertexAISettings("http://monitoring.invalid", base.resourceName(), base.credentialsKey(), "http://127.0.0.1:" + proxy.getAddress().getPort());
            GoogleClient client = GoogleClientConfig.create(proxied, secrets(Map.of(EnvironmentSecretResolver.PREFIX + "GOOGLE_SA_KEY", mapper.writeValueAsString(json))));

            assertEquals(List.of(), client.query("projects/my-project", "f", "start", "end", "3600s", null).timeSeries());
            assertTrue(requests.stream().anyMatch(request -> request.startsWith("POST http://oauth.invalid/token")), requests.toString());
            assertTrue(requests.stream().anyMatch(request -> request.startsWith("GET http://monitoring.invalid/v3/projects/my-project/timeSeries")), requests.toString());
        }
        finally {
            proxy.stop(0);
        }
    }

    @Test
    void rejectsInvalidProxyUrls()
    {
        LLMVertexAISettings base = settings("g", null);
        for (String url : List.of("http://localhost", "https://localhost:8080", "http://user:pass@localhost:8080", "http://localhost:8080/path"))
        {
            LLMVertexAISettings invalid = new LLMVertexAISettings(base.googleUrl(), base.resourceName(), null, url);
            assertThrows(IllegalStateException.class, () -> GoogleClientConfig.create(invalid, secrets(Map.of())), url);
        }
    }

    private static SecretResolver secrets(Map<String, String> environment)
    {
        return new EnvironmentSecretResolver(environment::get);
    }

    private static LLMVertexAISettings settings(String id, String credentialsKey)
    {
        return new LLMVertexAISettings("https://monitoring.googleapis.com", "projects/my-project", SecretKey.of(credentialsKey));
    }

    private static String serviceAccountJson() throws Exception
    {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
        String pem = "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\n";

        return JsonMapper.builderWithJackson2Defaults().build().writeValueAsString(Map.of(
            "type", "service_account",
            "project_id", "my-project",
            "private_key_id", "key-id",
            "private_key", pem,
            "client_email", "wombat@my-project.iam.gserviceaccount.com",
            "client_id", "1234567890",
            "token_uri", "https://oauth2.googleapis.com/token"
        ));
    }
}
