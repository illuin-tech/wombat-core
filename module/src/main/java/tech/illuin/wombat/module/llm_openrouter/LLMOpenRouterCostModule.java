package tech.illuin.wombat.module.llm_openrouter;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.module.llm_openrouter.cost.LLMOpenRouterCostResolver;

import java.util.Optional;

/**
 * Prices LLM activity at the prices the {@code openrouter} vocabulary of {@link LLMOpenRouterModule} gives its models.
 */
public class LLMOpenRouterCostModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "llm-openrouter-cost", ServiceFamily.LLM);

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Prices the tokens of LLM services at the prices of the [OpenRouter catalog](https://openrouter.ai/models), for the models known in its vocabulary.

            It estimates what traffic costs at OpenRouter's list prices, as of today: it measures no spend.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/llm-openrouter-cost)\
            """);
    }

    @Override
    public Optional<ProcessorFactory<WombatEvaluationResolver>> costResolver()
    {
        return Optional.of((services, asset) -> new LLMOpenRouterCostResolver(services.terms(), services.versions()));
    }
}
