package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.profile.ProfileOrigin;

/**
 * Where a profile inferred from a Kubernetes cluster comes from, from the most to the least faithful to the hardware.
 */
public enum KubernetesProfileOrigin implements ProfileOrigin
{
    /** The nodes' instance type, or their capacity when their provider is unknown. */
    NODES("Inferred from nodes", "The hardware is inferred from the capacity of the cluster's nodes"),
    /** The namespaces' resource quotas: a slice of the cluster, not its nodes. */
    RESOURCE_QUOTAS("Inferred from resource quotas", "The hardware is inferred from the resource quotas of the namespaces: a slice of the cluster"),
    /** The resources requested by the namespaces' containers: a slice of the cluster, not its nodes. */
    CONTAINER_REQUESTS("Inferred from container requests", "The hardware is inferred from the resources the containers request: a slice of the cluster"),
    /** The resource limits of the namespaces' containers, none of them requesting any. */
    CONTAINER_LIMITS("Inferred from container limits", "The hardware is inferred from the resource limits of the containers: a slice of the cluster"),
    ;

    private final String label;
    private final String description;

    KubernetesProfileOrigin(String label, String description)
    {
        this.label = label;
        this.description = description;
    }

    @Override
    public String label()
    {
        return this.label;
    }

    @Override
    public String description()
    {
        return this.description;
    }
}
