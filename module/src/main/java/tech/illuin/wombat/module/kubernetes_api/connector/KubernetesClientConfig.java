package tech.illuin.wombat.module.kubernetes_api.connector;

import io.fabric8.kubernetes.client.Config;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import io.fabric8.kubernetes.client.KubernetesClientException;
import io.fabric8.kubernetes.client.utils.Serialization;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIKubeconfigAuth;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIServiceAccountAuth;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

public class KubernetesClientConfig
{
    /** Where Kubernetes mounts the token and CA of a pod's ServiceAccount. */
    static final Path SERVICE_ACCOUNT = Path.of("/var/run/secrets/kubernetes.io/serviceaccount");

    public static KubernetesClientSupplier create(Asset asset, SecretResolver secrets)
    {
        return switch (settings(asset).auth())
        {
            case KubernetesAPIKubeconfigAuth kubeconfig -> new KubernetesClientSupplier(asset, secrets.requireAsync(kubeconfig.key().value()));
            case KubernetesAPIServiceAccountAuth serviceAccount -> new KubernetesClientSupplier(createWithServiceAccount(asset, System.getenv(), SERVICE_ACCOUNT));
            case null -> throw new IllegalStateException("Asset " + asset.identity().id() + " declares no auth");
        };
    }

    /**
     * A client of the cluster this process runs in, authenticated as its pod's ServiceAccount: the API server from the
     * {@code KUBERNETES_SERVICE_HOST} and {@code KUBERNETES_SERVICE_PORT} variables Kubernetes sets in every container,
     * the token and CA from the ServiceAccount's mount. The token is read again on every request, as the kubelet
     * rotates it. Nothing else is read (no kubeconfig, no {@code KUBERNETES_*} client settings), so the asset polls
     * this cluster whatever the environment.
     *
     * @throws IllegalStateException when this process does not run in a Kubernetes pod with a mounted ServiceAccount token
     */
    static KubernetesClient createWithServiceAccount(Asset asset, Map<String, String> environment, Path serviceAccount)
    {
        String host = environment.get("KUBERNETES_SERVICE_HOST");
        String port = environment.getOrDefault("KUBERNETES_SERVICE_PORT", "443");
        Path token = serviceAccount.resolve("token");
        Path ca = serviceAccount.resolve("ca.crt");
        if (host == null || host.isBlank() || !Files.isReadable(token) || !Files.isReadable(ca))
        {
            throw new IllegalStateException(
                "Asset " + asset.identity().id() + " uses its pod's ServiceAccount, but Wombat does not run in a Kubernetes pod with a ServiceAccount token mounted at " + serviceAccount
            );
        }

        Config config = Config.empty();
        config.setMasterUrl("https://" + (host.contains(":") ? "[" + host + "]" : host) + ":" + port);
        config.setCaCertFile(ca.toString());
        config.setOauthTokenProvider(() -> readToken(token));
        settings(asset).readTimeout().ifPresent(timeout -> config.setRequestTimeout((int) timeout.toMillis()));
        return new KubernetesClientBuilder().withConfig(config).build();
    }

    private static String readToken(Path token)
    {
        try {
            return Files.readString(token, StandardCharsets.UTF_8).strip();
        }
        catch (IOException e) {
            throw new UncheckedIOException("Cannot read the ServiceAccount token at " + token, e);
        }
    }

    /**
     * @throws IllegalArgumentException when the kubeconfig cannot be read, or lacks the asset's context
     */
    public static KubernetesClient create(Asset asset, String kubeconfig)
    {
        Config config = parse(kubeconfig, asset);
        reconcileHttpsProxy(config);
        settings(asset).readTimeout().ifPresent(timeout -> config.setRequestTimeout((int) timeout.toMillis()));
        return new KubernetesClientBuilder().withConfig(config).build();
    }

    /**
     * fabric8 reports an unreadable kubeconfig with its own exception, its YAML parser's, or a null pointer on a blank
     * one. They are all made an {@link IllegalArgumentException}, so a kubeconfig rotated into something unusable fails
     * the poll as an unknown context does.
     */
    private static Config parse(String kubeconfig, Asset asset)
    {
        if (kubeconfig.isBlank())
            throw new IllegalArgumentException("The kubeconfig of asset " + asset.identity().id() + " is blank");

        try {
            return Config.fromKubeconfig(context(asset)
                .map(context -> selectContext(kubeconfig, context, asset))
                .orElse(kubeconfig)
            );
        }
        catch (KubernetesClientException | YamlEngineException e) {
            throw new IllegalArgumentException("Cannot read the kubeconfig of asset " + asset.identity().id() + ": " + e.getMessage(), e);
        }
    }

    private static Optional<String> context(Asset asset)
    {
        return settings(asset).auth() instanceof KubernetesAPIKubeconfigAuth kubeconfig ? kubeconfig.context() : Optional.empty();
    }

    /**
     * fabric8 only takes a context alongside a kubeconfig file (its contents-and-context variant is deprecated for
     * removal), so the context is made the kubeconfig's current one instead. An unknown context fails here, where fabric8
     * would silently fall back to the kubeconfig's current context and poll another cluster.
     */
    private static String selectContext(String kubeconfig, String context, Asset asset)
    {
        io.fabric8.kubernetes.api.model.Config parsed = Serialization.unmarshal(kubeconfig, io.fabric8.kubernetes.api.model.Config.class);
        if (parsed.getContexts() == null || parsed.getContexts().stream().noneMatch(named -> context.equals(named.getName())))
            throw new IllegalArgumentException("Context " + context + " is not in the kubeconfig of asset " + asset.identity().id());

        parsed.setCurrentContext(context);
        return Serialization.asYaml(parsed);
    }

    /**
     * fabric8 routes a kubeconfig {@code proxy-url} into the {@code httpProxy} or {@code httpsProxy} slot based on
     * the <em>proxy's</em> own scheme (see {@code KubeConfigUtils}), but selects which slot to apply based on the
     * <em>API server's</em> scheme (see {@code HttpClientUtils}). An {@code http://} proxy fronting an
     * {@code https://} API server therefore lands in {@code httpProxy} and is never applied, so the client attempts
     * a direct TLS connection and the handshake is dropped. Mirror the proxy into {@code httpsProxy} so it is honored.
     */
    private static void reconcileHttpsProxy(Config config)
    {
        String masterUrl = config.getMasterUrl();
        String httpProxy = config.getHttpProxy();
        boolean httpsProxyMissing = config.getHttpsProxy() == null || config.getHttpsProxy().isEmpty();
        if (masterUrl != null && masterUrl.startsWith("https://") && httpsProxyMissing && httpProxy != null && !httpProxy.isEmpty())
            config.setHttpsProxy(httpProxy);
    }

    private static KubernetesAPISettings settings(Asset asset)
    {
        return (KubernetesAPISettings) asset.settings();
    }
}
