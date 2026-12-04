package tech.illuin.wombat.module.llm_metrics.cost;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMActivityData;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.cost.commons.AssetCost;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.cost.commons.ServiceCost;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class LLMSpendCostResolverTest
{
    private static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "llm-openrouter", ActivityRegime.MEASURED, ServiceFamily.LLM);
    private static final TimeRange RANGE = new TimeRange(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"));

    private final LLMSpendCostResolver resolver = new LLMSpendCostResolver();

    @Test
    void accept_theAssetsOfTheLLMFamily()
    {
        assertTrue(this.resolver.accept(asset(TYPE)));
        assertFalse(this.resolver.accept(asset(AssetType.of("tech.illuin", "wombat-module", "kubernetes-api", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER))));
    }

    @Test
    void resolve_pricesEachServiceAtItsSpend_keepingTheCurrenciesApart_andWarnsOfOneWithNone()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset(TYPE), asset(TYPE).profile(), activity(Map.of(
            "sonnet", service(Money.of(1.5, "USD")),
            "mistral", service(Money.of(0.5, "EUR").plus(Money.of(0.25, "USD"))),
            "free", service(Money.of(0, "USD")),
            "unreported", service(Money.NONE)
        ), Set.of()));

        assertEquals(Money.of(1.75, "USD").plus(Money.of(0.5, "EUR")), cost.cost());
        assertEquals(Set.of("sonnet", "mistral", "free"), Set.copyOf(cost.serviceCosts().stream().map(ServiceCost::serviceId).toList()));
        assertEquals(List.of("The source of service unreported reports no spend: it is left out of the cost"), cost.warnings());
        assertEquals(RANGE, cost.range());
    }

    @Test
    void resolve_pricesOnlyTheServicesTheActivityIsFilteredOn()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset(TYPE), asset(TYPE).profile(), activity(Map.of("a", service(Money.of(1, "USD")), "b", service(Money.of(2, "USD"))), Set.of("b")));

        assertEquals(Money.of(2, "USD"), cost.cost());
        assertEquals(List.of(), cost.warnings());
    }

    private static LLMServiceActivity service(Money spend)
    {
        return new LLMServiceActivity(ModelProviderId.of("openrouter:anthropic"), ModelId.of("openrouter:anthropic/claude"), FRANCE, TokenUsage.of(OUTPUT, 10), 1, spend);
    }

    private static LLMActivityData activity(Map<String, LLMServiceActivity> services, Set<String> serviceIds)
    {
        return new LLMActivityData(ActivityRegime.MEASURED, serviceIds, RANGE, services);
    }

    private static Asset asset(AssetType type)
    {
        Asset asset = mock(Asset.class);
        when(asset.identity()).thenReturn(AssetIdentity.of("openrouter", "prod", type));
        when(asset.type()).thenReturn(type);
        return asset;
    }
}
