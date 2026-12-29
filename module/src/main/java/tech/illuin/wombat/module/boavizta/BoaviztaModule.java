package tech.illuin.wombat.module.boavizta;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClient;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClientConfig;
import tech.illuin.wombat.module.boavizta.impact.BoaviztaEvaluationResolver;
import tech.illuin.wombat.module.boavizta.referential.BoaviztaReferential;

import java.util.Optional;

import static tech.illuin.wombat.module.boavizta.BoaviztaSettings.DEFAULT;

public class BoaviztaModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "boavizta", ServiceFamily.KUBERNETES_CONTAINER);
    /** The cloud providers and instance types the Boavizta API takes */
    public static final Vocabulary VOCABULARY = Vocabulary.of("boavizta");

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Estimates the environmental impacts (GHG emissions, primary energy, abiotic depletion) of server and container workloads with [BoaviztAPI](https://doc.api.boavizta.org/), covering both the use and the manufacture of the hardware.

            It serves every asset of the family with a server profile, calling the public BoaviztAPI or a self-hosted instance.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/boavizta)\
            """);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(BoaviztaSettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> new BoaviztaReferential(client(services)));
    }

    @Override
    public Optional<ProcessorFactory<WombatEvaluationResolver>> impactResolver()
    {
        return Optional.of((services, asset) -> new BoaviztaEvaluationResolver(client(services), services.terms(), asset.type(), settings(services).defaultLocation()));
    }

    private static BoaviztaClient client(WombatServices services)
    {
        BoaviztaSettings settings = settings(services);
        return BoaviztaClientConfig.create(settings.uri(), settings.proxyUrl());
    }

    private static BoaviztaSettings settings(WombatServices services)
    {
        return services.settings(TYPE, BoaviztaSettings.class).orElse(DEFAULT);
    }
}
