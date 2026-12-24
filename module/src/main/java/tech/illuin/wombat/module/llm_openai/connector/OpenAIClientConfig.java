package tech.illuin.wombat.module.llm_openai.connector;

import feign.Client;
import feign.Feign;
import feign.jackson.JacksonDecoder;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.module.llm_openai.LLMOpenAISettings;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;

public class OpenAIClientConfig
{
    public static OpenAIUsageClient create(LLMOpenAISettings settings, SecretResolver secrets)
    {
        return create(settings, secrets, null);
    }

    /**
     * @param client the HTTP client to use, {@code null} for Feign's default (or a proxied one when the asset sets a
     *               proxy-url); exposed so tests can capture requests without a network
     */
    public static OpenAIUsageClient create(LLMOpenAISettings settings, SecretResolver secrets, Client client)
    {
        Feign.Builder builder = Feign.builder()
            .decoder(new JacksonDecoder())
            .requestInterceptor(new OpenAIHeadersInterceptor(secrets.requireAsync(settings.adminKey().value())));

        if (client != null)
            builder.client(client);
        else if (settings.proxyUrl() != null && !settings.proxyUrl().isBlank())
        {
            URI proxy = URI.create(settings.proxyUrl());
            if (proxy.getHost() == null || proxy.getPort() == -1)
                throw new IllegalStateException("proxy-url must include a host and port, got: " + settings.proxyUrl());
            builder.client(new Client.Proxied(null, null, new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxy.getHost(), proxy.getPort()))));
        }

        return builder.target(OpenAIUsageClient.class, settings.resolvedApiUrl());
    }
}
