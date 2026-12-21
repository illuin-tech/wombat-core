package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.term.ServerProviderId;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Tells the provider, the instance type and the region of cluster nodes from what Kubernetes exposes of them: the nodes'
 * {@code spec.providerID} and labels, or the host name of a managed cluster's API server.
 */
public final class CloudPlacement
{
    public static final String INSTANCE_TYPE_LABEL = "node.kubernetes.io/instance-type";
    public static final String LEGACY_INSTANCE_TYPE_LABEL = "beta.kubernetes.io/instance-type";
    public static final String REGION_LABEL = "topology.kubernetes.io/region";
    public static final String LEGACY_REGION_LABEL = "failure-domain.beta.kubernetes.io/region";

    /** {@code spec.providerID} schemes; {@code openstack} is not one, OVHcloud sharing it with every OpenStack cloud. */
    private static final Map<String, CloudProvider> PROVIDER_ID_SCHEMES = Map.of(
        "aws", CloudProvider.aws,
        "gce", CloudProvider.gcp,
        "azure", CloudProvider.azure,
        "scaleway", CloudProvider.scaleway
    );

    /** Label prefixes the managed offers set on their nodes. */
    private static final Map<String, CloudProvider> LABEL_PREFIXES = Map.of(
        "eks.amazonaws.com/", CloudProvider.aws,
        "cloud.google.com/gke-", CloudProvider.gcp,
        "kubernetes.azure.com/", CloudProvider.azure,
        "node.k8s.ovh/", CloudProvider.ovhcloud,
        "k8s.ovh.net/", CloudProvider.ovhcloud,
        "k8s.scaleway.com/", CloudProvider.scaleway
    );

    /** Domains of the managed API servers. */
    private static final Map<String, CloudProvider> API_SERVER_DOMAINS = Map.of(
        ".eks.amazonaws.com", CloudProvider.aws,
        ".gke.goog", CloudProvider.gcp,
        ".azmk8s.io", CloudProvider.azure,
        ".k8s.ovh.net", CloudProvider.ovhcloud,
        ".scw.cloud", CloudProvider.scaleway
    );

    private CloudPlacement() {}

    /**
     * @return the provider of a node, from the scheme of its {@code spec.providerID} or else its provider-specific labels
     */
    public static Optional<ServerProviderId> provider(String providerId, Map<String, String> labels)
    {
        if (providerId != null && providerId.contains("://"))
        {
            CloudProvider fromScheme = PROVIDER_ID_SCHEMES.get(providerId.substring(0, providerId.indexOf("://")).toLowerCase(Locale.ROOT));
            if (fromScheme != null)
                return Optional.of(fromScheme.term());
        }

        return labels.keySet().stream()
            .flatMap(key -> LABEL_PREFIXES.entrySet().stream().filter(prefix -> key.startsWith(prefix.getKey())))
            .map(Map.Entry::getValue)
            .map(CloudProvider::term)
            .findFirst();
    }

    /**
     * @return the instance type of a node, from its well-known label
     */
    public static Optional<String> instanceType(Map<String, String> labels)
    {
        return firstLabel(labels, INSTANCE_TYPE_LABEL, LEGACY_INSTANCE_TYPE_LABEL);
    }

    /**
     * @return the cloud region of a node, from its well-known label, e.g. {@code eu-west-3}
     */
    public static Optional<String> region(Map<String, String> labels)
    {
        return firstLabel(labels, REGION_LABEL, LEGACY_REGION_LABEL);
    }

    /**
     * @return the provider of a managed cluster, from the host name of its API server, e.g.
     *     {@code ABC.gr7.eu-west-3.eks.amazonaws.com} or {@code my-cluster.hcp.francecentral.azmk8s.io}
     */
    public static Optional<ServerProviderId> apiServerProvider(String host)
    {
        if (host == null)
            return Optional.empty();

        String lowerHost = host.toLowerCase(Locale.ROOT);
        return API_SERVER_DOMAINS.entrySet().stream()
            .filter(domain -> lowerHost.endsWith(domain.getKey()))
            .map(Map.Entry::getValue)
            .map(CloudProvider::term)
            .findFirst();
    }

    private static Optional<String> firstLabel(Map<String, String> labels, String... keys)
    {
        return Stream.of(keys)
            .map(labels::get)
            .filter(value -> value != null && !value.isBlank())
            .findFirst();
    }

}
