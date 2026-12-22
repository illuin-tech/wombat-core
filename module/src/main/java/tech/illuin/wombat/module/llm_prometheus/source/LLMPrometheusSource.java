package tech.illuin.wombat.module.llm_prometheus.source;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusProfile;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusSettings;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.secret.MissingSecretException;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.core.source.WombatSourceException;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.core.source.data.MetricData;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static java.util.Collections.emptyList;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

public class LLMPrometheusSource implements WombatSource
{
    private final PrometheusClient client;

    private static final Logger logger = LoggerFactory.getLogger(LLMPrometheusSource.class);

    public LLMPrometheusSource(PrometheusClient client)
    {
        this.client = client;
    }

    @Override
    public boolean accept(Asset asset)
    {
        return asset.settings() instanceof LLMPrometheusSettings;
    }

    @Override
    public List<MetricData> source(
        AssetIdentity identity,
        Profile declared,
        Settings settings,
        Instant heartbeat,
        Instant lastActivation
    ) throws WombatSourceException
    {
        LLMPrometheusProfile profile = (LLMPrometheusProfile) declared;

        String assetId = identity.id();
        String query = profile.dynamicProfile().query();
        logger.debug("Sampling output tokens for LLM asset {} with query '{}'", assetId, query);

        PrometheusQueryResponse response;
        try {
            response = this.client.query(query);
        }
        catch (FeignException | MissingSecretException e) {
            throw new WombatSourceException("Prometheus query failed for asset " + assetId + ": " + e.getMessage(), e);
        }

        Optional<LLMData> data = Optional.ofNullable(response)
            .map(res -> res.firstValue().orElse(0.0d))
            .map(value -> Math.max(0L, Math.round(value)))
            .map(outputTokens -> new LLMData(
                profile.model().value(),
                profile.provider(),
                profile.model(),
                profile.location(),
                TokenUsage.of(OUTPUT, outputTokens),
                1, //TODO: this should be modeled, at least as an optional metric ; we could use different strategies such "as-reported" or "inferred based on typical output-token sizes"
                Money.NONE
            ));

        if (data.isPresent())
            return List.of(data.get());

        logger.warn("Prometheus query for LLM asset {} returned no data, recording 0 tokens", assetId);
        return emptyList();
    }
}
