package tech.illuin.wombat.module.llm_prometheus.source;

import tech.illuin.wombat.core.asset.Asset;
import com.fasterxml.jackson.databind.node.TextNode;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.source.WombatSourceException;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusSettings;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusProfile;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class LLMPrometheusSourceTest
{
    @Test
    void sample_emitsLLMDataWithProviderModelAndLocation() throws WombatSourceException
    {
        PrometheusClient client = mock(PrometheusClient.class);
        LLMPrometheusProfile profile = new LLMPrometheusProfile(
            ModelProviderId.of("mistralai"),
            ModelId.of("mistral-large-latest"),
            FRANCE,
            new LLMPrometheusProfile.DynamicProfile("sum(vllm:num_tokens_total)")
        );
        Asset asset = Asset.of(AssetIdentity.of("llm-prom", "prod", LLMPrometheusModule.TYPE), LLMPrometheusModule.TYPE, profile, new LLMPrometheusSettings("http://localhost:9090", null, null, null, Period.ZERO));

        PrometheusQueryResponse.Result res = new PrometheusQueryResponse.Result(
            null,
            List.of(new TextNode("1700000000"), new TextNode("420.0"))
        );
        PrometheusQueryResponse.Data data = new PrometheusQueryResponse.Data("vector", List.of(res));
        PrometheusQueryResponse response = new PrometheusQueryResponse("success", data);

        when(client.query("sum(vllm:num_tokens_total)")).thenReturn(response);

        LLMPrometheusSource source = new LLMPrometheusSource(client);

        List<MetricData> dataList = sample(source, Instant.now(), null, asset);
        assertEquals(1, dataList.size());
        assertInstanceOf(LLMData.class, dataList.getFirst());

        LLMData llmData = (LLMData) dataList.getFirst();
        assertEquals("wombat:mistral-large-latest", llmData.serviceId());
        assertEquals(ModelProviderId.of("mistralai"), llmData.provider());
        assertEquals(ModelId.of("mistral-large-latest"), llmData.model());
        assertEquals(Country.FRANCE, llmData.location());
        assertEquals(420L, llmData.tokens().by(OUTPUT).orElseThrow());
    }

    @Test
    void sample_wrapsAnUnreachablePrometheus()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        Request request = Request.create(Request.HttpMethod.GET, "/", Map.of(), null, StandardCharsets.UTF_8, null);
        when(client.query("q")).thenThrow(new FeignException.ServiceUnavailable("down", request, null, Map.of()));

        WombatSourceException e = assertThrows(WombatSourceException.class, () -> sample(new LLMPrometheusSource(client), Instant.now(), null, asset()));

        assertTrue(e.getMessage().contains("llm-prom"), e.getMessage());
    }

    @Test
    void sample_wrapsAnUnboundPassword()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query("q")).thenThrow(new MissingSecretException("PROM_PASSWORD"));

        WombatSourceException e = assertThrows(WombatSourceException.class, () -> sample(new LLMPrometheusSource(client), Instant.now(), null, asset()));

        assertInstanceOf(MissingSecretException.class, e.getCause());
    }

    private static Asset asset()
    {
        return Asset.of(AssetIdentity.of("llm-prom", "prod", LLMPrometheusModule.TYPE), LLMPrometheusModule.TYPE, new LLMPrometheusProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, new LLMPrometheusProfile.DynamicProfile("q")), new LLMPrometheusSettings("http://localhost:9090", null, "user", SecretKey.of("PROM_PASSWORD"), Period.ZERO));
    }

    private static List<MetricData> sample(LLMPrometheusSource source, Instant heartbeat, Instant lastActivation, Asset asset) throws WombatSourceException
    {
        return source.source(asset.identity(), asset.profile(), asset.settings(), heartbeat, lastActivation);
    }
}
