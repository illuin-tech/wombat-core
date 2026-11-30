package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.secret.SecretKey;

import java.util.Optional;

@JsonClassDescription("A kubeconfig, whose contents a secret holds")
public record KubernetesAPIKubeconfigAuth(
    @NotNull @JsonPropertyDescription("Secret holding the kubeconfig contents") SecretKey key,
    @JsonPropertyDescription("Kubeconfig context to target, the active one when omitted") Optional<String> context
) implements KubernetesAPIAuth
{
    public KubernetesAPIKubeconfigAuth
    {
        context = context != null ? context : Optional.empty();
    }

    public KubernetesAPIKubeconfigAuth(SecretKey key)
    {
        this(key, Optional.empty());
    }
}
