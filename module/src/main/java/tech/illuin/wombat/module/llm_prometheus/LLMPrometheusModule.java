package tech.illuin.wombat.module.llm_prometheus;

import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.module.service.prometheus.PrometheusClientConfig;
import tech.illuin.wombat.module.llm_prometheus.source.LLMPrometheusSource;

import java.util.Optional;

public class LLMPrometheusModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "llm-prometheus", ActivityRegime.MEASURED, ServiceFamily.LLM);

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Sources the requests and tokens per model of LLM serving engines and gateways (vLLM, LiteLLM, Ollama, TGI…) from [Prometheus](https://prometheus.io/docs/prometheus/latest/querying/basics/), with PromQL expressions.

            It fits self-hosted models and API gateways that expose their usage as Prometheus metrics.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/llm-prometheus)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(LLMPrometheusProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(LLMPrometheusSettings.class);
    }

    @Override
    public Optional<ProcessorFactory<WombatSource>> source()
    {
        return Optional.of((services, asset) -> new LLMPrometheusSource(
            PrometheusClientConfig.create((LLMPrometheusSettings) asset.settings(), services.secrets())
        ));
    }
}
