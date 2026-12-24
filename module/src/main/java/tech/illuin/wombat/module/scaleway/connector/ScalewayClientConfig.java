package tech.illuin.wombat.module.scaleway.connector;

import feign.Client;
import feign.Feign;
import feign.jackson.JacksonDecoder;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;

public class ScalewayClientConfig
{
    /**
     * @param uri the API's base URI, e.g. {@code https://api.scaleway.com}
     * @param proxyUrl an HTTP proxy as {@code http://host:port}, {@code null} or blank for none
     */
    public static ScalewayClient create(String uri, String proxyUrl)
    {
        return create(uri, proxyUrl, null);
    }

    /**
     * @param client the HTTP client to use, {@code null} for Feign's default (or a proxied one when a proxy-url is
     *               given); exposed so tests can capture requests without a network
     */
    public static ScalewayClient create(String uri, String proxyUrl, Client client)
    {
        Feign.Builder builder = Feign.builder()
            .decoder(new JacksonDecoder());

        if (client != null)
            builder.client(client);
        else if (proxyUrl != null && !proxyUrl.isBlank())
        {
            URI proxy = URI.create(proxyUrl);
            if (proxy.getHost() == null || proxy.getPort() == -1)
                throw new IllegalArgumentException("scaleway proxy-url must include a host and port, got: " + proxyUrl);
            builder.client(new Client.Proxied(null, null, new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxy.getHost(), proxy.getPort()))));
        }

        return builder.target(ScalewayClient.class, uri);
    }
}
