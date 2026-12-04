package tech.illuin.wombat.module.openmodels.connector;

import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.module.openmodels.connector.model.OpenModelsPage;

/**
 * The registry's public API, read 100 items a page, the most it serves.
 */
public interface OpenModelsClient
{
    @RequestLine("GET /api/models?page={page}&limit=100")
    OpenModelsPage models(@Param("page") int page);

    @RequestLine("GET /api/providers?page={page}&limit=100")
    OpenModelsPage providers(@Param("page") int page);
}
