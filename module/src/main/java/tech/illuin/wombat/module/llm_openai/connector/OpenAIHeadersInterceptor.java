package tech.illuin.wombat.module.llm_openai.connector;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import tech.illuin.wombat.core.secret.Secret;

public class OpenAIHeadersInterceptor implements RequestInterceptor
{
    private final Secret adminKey;

    public OpenAIHeadersInterceptor(Secret adminKey)
    {
        this.adminKey = adminKey;
    }

    @Override
    public void apply(RequestTemplate requestTemplate)
    {
        requestTemplate.header("Authorization", "Bearer " + this.adminKey.fetch());
    }
}
