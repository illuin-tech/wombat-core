package tech.illuin.wombat.module.llm_openrouter.connector;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Client;
import feign.Feign;
import feign.jackson.JacksonDecoder;
import feign.jackson.JacksonEncoder;
import tech.illuin.wombat.core.secret.Secret;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterSettings;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;

public class OpenRouterClientConfig
{
    /**
     * @param managementKey the key sent on each call, {@code null} for the public endpoints only
     */
    public static OpenRouterClient create(LLMOpenRouterSettings settings, Secret managementKey)
    {
        return create(settings, managementKey, null);
    }

    /**
     * @param client the HTTP client to use, {@code null} for Feign's default (or a proxied one when a proxy-url is
     *               given); exposed so tests can capture requests without a network
     */
    public static OpenRouterClient create(LLMOpenRouterSettings settings, Secret managementKey, Client client)
    {
        Feign.Builder builder = Feign.builder()
            .encoder(new JacksonEncoder(new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_EMPTY)))
            .decoder(new JacksonDecoder());

        if (managementKey != null)
            builder.requestInterceptor(new OpenRouterAuthInterceptor(managementKey));

        if (client != null)
            builder.client(client);
        else if (settings.proxyUrl() != null && !settings.proxyUrl().isBlank())
        {
            URI proxy = URI.create(settings.proxyUrl());
            if (proxy.getHost() == null || proxy.getPort() == -1)
                throw new IllegalArgumentException("openrouter proxy-url must include a host and port, got: " + settings.proxyUrl());
            builder.client(new Client.Proxied(null, null, new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxy.getHost(), proxy.getPort()))));
        }

        return builder.target(OpenRouterClient.class, settings.apiUrl());
    }
}
