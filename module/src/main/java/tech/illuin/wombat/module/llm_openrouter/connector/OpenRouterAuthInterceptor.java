package tech.illuin.wombat.module.llm_openrouter.connector;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import tech.illuin.wombat.core.secret.Secret;

public class OpenRouterAuthInterceptor implements RequestInterceptor
{
    private final Secret managementKey;

    public OpenRouterAuthInterceptor(Secret managementKey)
    {
        this.managementKey = managementKey;
    }

    @Override
    public void apply(RequestTemplate requestTemplate)
    {
        requestTemplate.header("Authorization", "Bearer " + this.managementKey.fetch());
    }
}
