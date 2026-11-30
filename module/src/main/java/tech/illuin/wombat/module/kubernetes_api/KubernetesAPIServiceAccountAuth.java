package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.annotation.JsonClassDescription;

/**
 * The cluster Wombat runs in, polled with its pod's ServiceAccount: the API server from the variables Kubernetes sets in
 * every container, the token and CA from the ServiceAccount's mount.
 */
@JsonClassDescription("The ServiceAccount of Wombat's pod, to poll the cluster Wombat runs in")
public record KubernetesAPIServiceAccountAuth() implements KubernetesAPIAuth
{
}
