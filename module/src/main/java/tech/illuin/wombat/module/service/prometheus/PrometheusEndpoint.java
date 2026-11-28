package tech.illuin.wombat.module.service.prometheus;

import tech.illuin.wombat.core.secret.SecretKey;

/**
 * The connection settings of an asset polled from Prometheus, which its record components provide.
 */
public interface PrometheusEndpoint
{
    String prometheusUrl();

    String proxyUrl();

    String username();

    SecretKey passwordKey();

    default boolean usesBasicAuth()
    {
        return this.username() != null && !this.username().isBlank();
    }
}
