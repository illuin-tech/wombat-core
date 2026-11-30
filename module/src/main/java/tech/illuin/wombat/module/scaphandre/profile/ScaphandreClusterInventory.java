package tech.illuin.wombat.module.scaphandre.profile;

import feign.FeignException;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory;
import tech.illuin.wombat.module.kubernetes_api.profile.InventoryUnavailableException;
import tech.illuin.wombat.module.kubernetes_api.profile.ResourceAmount;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.label;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.matchers;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.results;
import static tech.illuin.wombat.module.service.prometheus.PrometheusVectors.sample;

/**
 * The nodes of a cluster as kube-state-metrics exports them to Prometheus, for {@code KubernetesProfileInference}.
 * <p>
 * Nodes are told with their capacity only, never a provider or labels: Scaphandre's nodes are bare servers, so the
 * inference sizes a server after them rather than looking up a cloud instance type. A copy of the kepler module's, the two
 * modules not depending on each other. Quotas and pods are not read: they
 * come from the same kube-state-metrics, so they could not stand in for nodes it does not export.
 */
public final class ScaphandreClusterInventory implements ClusterInventory
{
    private final PrometheusClient client;
    private final String selector;

    private static final String CAPACITY = "max by (node, resource) (kube_node_status_capacity{%s})";

    /**
     * @param selector label matchers added to the series selector, none when null
     */
    public ScaphandreClusterInventory(PrometheusClient client, String selector)
    {
        this.client = client;
        this.selector = selector;
    }

    @Override
    public List<Node> nodes() throws InventoryUnavailableException
    {
        PrometheusQueryResponse response;
        try {
            response = this.client.query(CAPACITY.formatted(matchers("resource=~\"cpu|memory\"", this.selector)));
        }
        catch (FeignException | MissingSecretException e) {
            throw new InventoryUnavailableException("cannot query Prometheus: " + e.getMessage(), e);
        }

        Map<String, ResourceAmount> capacities = new TreeMap<>();
        for (PrometheusQueryResponse.Result result : results(response))
        {
            double value = sample(result).orElse(0.0);
            ResourceAmount amount = switch (label(result, "resource"))
            {
                case "cpu" -> new ResourceAmount(value, 0);
                case "memory" -> new ResourceAmount(0, value);
                default -> ResourceAmount.ZERO;
            };
            capacities.merge(label(result, "node"), amount, ResourceAmount::plus);
        }
        if (capacities.isEmpty())
            throw new InventoryUnavailableException("no node capacity in Prometheus, from kube-state-metrics");

        return capacities.entrySet().stream()
            .map(capacity -> new Node(capacity.getKey(), null, Map.of(), capacity.getValue()))
            .toList();
    }

    @Override
    public List<Quota> quotas(String namespace) throws InventoryUnavailableException
    {
        throw new InventoryUnavailableException("quotas are not read from Prometheus");
    }

    @Override
    public List<Pod> pods(Set<String> namespaces) throws InventoryUnavailableException
    {
        throw new InventoryUnavailableException("pods are not read from Prometheus");
    }

    @Override
    public Optional<String> apiServerHost()
    {
        return Optional.empty();
    }

    @Override
    public void close() {}
}
