package tech.illuin.wombat.module.ecologits;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.module.ModuleSettings;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClientConfig;
import tech.illuin.wombat.module.ecologits.impact.EcologitsEvaluationResolver;

import java.util.Optional;

import static tech.illuin.wombat.module.ecologits.EcologitsSettings.DEFAULT;

public class EcologitsModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "ecologits", ServiceFamily.LLM);

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Estimates the environmental impacts of LLM inferences with [EcoLogits](https://ecologits.ai/), from the
            model, its provider and the tokens it generates.

            It serves every asset of the family with an LLM profile, calling the public EcoLogits API or a self-hosted instance.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/ecologits)
            """);
    }

    @Override
    public Optional<Class<? extends ModuleSettings>> settingsClass()
    {
        return Optional.of(EcologitsSettings.class);
    }

    @Override
    public Optional<ProcessorFactory<WombatEvaluationResolver>> impactResolver()
    {
        return Optional.of((services, asset) -> {
            EcologitsSettings settings = services.settings(TYPE, EcologitsSettings.class).orElse(DEFAULT);
            return new EcologitsEvaluationResolver(EcologitsClientConfig.create(settings.uri(), settings.proxyUrl()));
        });
    }
}
