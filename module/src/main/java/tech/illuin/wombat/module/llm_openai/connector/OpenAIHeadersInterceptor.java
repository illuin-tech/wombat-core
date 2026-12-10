package tech.illuin.wombat.module.llm_openai.connector;

import feign.RequestInterceptor;
import feign.RequestTemplate;

public class OpenAIHeadersInterceptor implements RequestInterceptor
{
    private final String adminKey;

    public OpenAIHeadersInterceptor(String adminKey)
    {
        this.adminKey = adminKey;
    }

    @Override
    public void apply(RequestTemplate requestTemplate)
    {
        requestTemplate.header("Authorization", "Bearer " + this.adminKey);
    }
}
