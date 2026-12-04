package tech.illuin.wombat.module.models_dev.connector;

import feign.RequestLine;
import tech.illuin.wombat.module.models_dev.connector.model.ModelsDevProvider;

import java.util.Map;

public interface ModelsDevClient
{
    /**
     * @return the whole catalog, by provider id
     */
    @RequestLine("GET /api.json")
    Map<String, ModelsDevProvider> catalog();
}
