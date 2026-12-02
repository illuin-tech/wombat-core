package tech.illuin.wombat.module.ecologits.connector;

import feign.Headers;
import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationRequest;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse;

public interface EcologitsClient
{
    @RequestLine("POST /v1beta/estimations")
    @Headers("Content-Type: application/json")
    EcologitsEstimationResponse estimate(EcologitsEstimationRequest request);

    @RequestLine("GET /v1beta/models/{provider}")
    EcologitsModelsResponse models(@Param("provider") String provider);
}
