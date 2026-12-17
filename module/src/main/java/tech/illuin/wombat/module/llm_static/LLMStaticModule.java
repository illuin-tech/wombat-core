package tech.illuin.wombat.module.llm_static;

import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.module.llm_static.activity.LLMStaticActivityResolver;

import java.util.Optional;

public class LLMStaticModule implements WombatModule
{
    public static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "llm-static", ActivityRegime.MODELED, ServiceFamily.LLM);

    @Override
    public AssetType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Models the requests and tokens of LLM usage from declared yearly volumes per model and the scenarios that shape them over time (constant, daytime, nightly batches), with no connection nor credentials.

            It fits footprint and cost forecasts of AI features before they reach production.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/llm-static)\
            """);
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return Optional.of(LLMStaticProfile.class);
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return Optional.of((services, asset) -> new LLMStaticActivityResolver());
    }
}
