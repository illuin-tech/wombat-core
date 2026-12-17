package tech.illuin.wombat.module.kepler;

import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.module.kepler.profile.KeplerProfileResolver;
import tech.illuin.wombat.module.kepler.source.KeplerSource;
import tech.illuin.wombat.module.service.prometheus.PrometheusClientConfig;

import java.util.Optional;

/**
 * Sources the CPU usage and electric power of Kubernetes containers from the metrics Kepler exports to Prometheus.
 */
public class KeplerModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "kepler", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Sources the CPU usage and electric power of Kubernetes containers from the metrics a [Kepler](https://sustainable-computing.io/) instance exports to Prometheus.

            It fits bare-metal nodes whose CPUs expose energy meters (RAPL or hwmon): their power is measured rather than modeled. Managed cloud node pools expose no such meters.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/kepler)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(KeplerServerProfile.class);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(KeplerSettings.class);
    }

    @Override
    public Optional<ProcessorFactory<WombatSource>> source()
    {
        return Optional.of((services, asset) -> new KeplerSource(
            PrometheusClientConfig.create((KeplerSettings) asset.settings(), services.secrets())
        ));
    }

    /**
     * Infers the profile of assets declaring an inferred one, from the Prometheus server they are polled from.
     */
    @Override
    public Optional<ProcessorFactory<WombatProfileResolver>> profileResolver()
    {
        return Optional.of((services, asset) -> new KeplerProfileResolver(
            PrometheusClientConfig.create((KeplerSettings) asset.settings(), services.secrets()),
            ((KeplerSettings) asset.settings()).selector(),
            services.versions()
        ));
    }
}
