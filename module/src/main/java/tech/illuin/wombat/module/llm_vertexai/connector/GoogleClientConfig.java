package tech.illuin.wombat.module.llm_vertexai.connector;

import feign.Feign;
import feign.Client;
import feign.jackson.JacksonDecoder;
import tech.illuin.wombat.core.secret.Secret;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAISettings;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;

public class GoogleClientConfig
{
    public static GoogleClient create(LLMVertexAISettings properties, SecretResolver secrets)
    {
        return create(properties, secrets, null);
    }

    public static GoogleClient create(LLMVertexAISettings properties, SecretResolver secrets, Client client)
    {
        Secret serviceAccountKey = properties.usesServiceAccountKey()
            ? secrets.requireAsync(properties.credentialsKey().value())
            : null;

        Proxy proxy = null;
        if (properties.proxyUrl() != null && !properties.proxyUrl().isBlank())
        {
            URI uri = URI.create(properties.proxyUrl());
            if (!"http".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getPort() <= 0
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || (uri.getPath() != null && !uri.getPath().isEmpty() && !"/".equals(uri.getPath())))
                throw new IllegalStateException("proxy-url must be an HTTP URL with a host and port and no credentials, path, query or fragment");
            proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(uri.getHost(), uri.getPort()));
        }

        Feign.Builder builder = Feign.builder()
            .decoder(new JacksonDecoder())
            .requestInterceptor(new GoogleAuthInterceptor(serviceAccountKey, proxy));

        if (client != null)
            builder.client(client);
        else if (proxy != null)
            builder.client(new Client.Proxied(null, null, proxy));

        return builder.target(GoogleClient.class, properties.googleUrl());
    }
}
