package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

@JsonClassDescription("How the cluster's API is reached: a kubeconfig held by a secret, or the ServiceAccount of Wombat's own pod")
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = KubernetesAPIKubeconfigAuth.class, name = "kubeconfig"),
    @JsonSubTypes.Type(value = KubernetesAPIServiceAccountAuth.class, name = "service-account")
})
public sealed interface KubernetesAPIAuth permits KubernetesAPIKubeconfigAuth, KubernetesAPIServiceAccountAuth
{
}
