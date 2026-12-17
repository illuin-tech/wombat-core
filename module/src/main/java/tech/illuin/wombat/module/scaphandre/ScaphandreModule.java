package tech.illuin.wombat.module.scaphandre;

import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.module.scaphandre.profile.ScaphandreProfileResolver;
import tech.illuin.wombat.module.scaphandre.source.ScaphandreSource;
import tech.illuin.wombat.module.service.prometheus.PrometheusClientConfig;

import java.util.Optional;

/**
 * Sources the CPU usage and electric power of Kubernetes containers from the metrics Scaphandre exports to Prometheus,
 * named after kube-state-metrics' containers.
 */
public class ScaphandreModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "scaphandre", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Sources the CPU usage and electric power of Kubernetes containers from the metrics a [Scaphandre](https://hubblo-org.github.io/scaphandre-documentation/) instance exports to Prometheus.

            It fits bare-metal nodes whose CPUs expose RAPL: their power is measured rather than modeled. Managed cloud node pools expose no such meters.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/scaphandre)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(ScaphandreServerProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(ScaphandreSettings.class);
    }

    @Override
    public Optional<ProcessorFactory<WombatSource>> source()
    {
        return Optional.of((services, asset) -> new ScaphandreSource(
            PrometheusClientConfig.create((ScaphandreSettings) asset.settings(), services.secrets())
        ));
    }

    /**
     * Infers the profile of assets declaring an inferred one, from the Prometheus server they are polled from.
     */
    @Override
    public Optional<ProcessorFactory<WombatProfileResolver>> profileResolver()
    {
        return Optional.of((services, asset) -> new ScaphandreProfileResolver(
            PrometheusClientConfig.create((ScaphandreSettings) asset.settings(), services.secrets()),
            ((ScaphandreSettings) asset.settings()).selector(),
            services.versions()
        ));
    }
}
