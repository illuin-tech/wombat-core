package tech.illuin.wombat.module.kubernetes_metrics.cost;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.kubernetes.CPUUsage;
import tech.illuin.wombat.core.activity.kubernetes.KubernetesActivityData;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KubernetesSpendCostResolverTest
{
    private static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "kubernetes-api", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
    private static final TimeRange RANGE = new TimeRange(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"));

    private final KubernetesSpendCostResolver resolver = new KubernetesSpendCostResolver();

    @Test
    void resolve_pricesEachContainerAtItsSpend_withinTheFilter()
    {
        Map<String, Money> spend = Map.of("api", Money.of(0.12, "EUR"), "worker", Money.of(0.03, "USD"), "batch", Money.of(1, "EUR"));

        AssetCost cost = (AssetCost) this.resolver.resolve(asset(), asset().profile(), activity(Set.of("api", "worker"), spend));

        assertTrue(this.resolver.accept(asset()));
        assertEquals(Money.of(0.12, "EUR").plus(Money.of(0.03, "USD")), cost.cost());
        assertEquals(Set.of("api", "worker"), Set.copyOf(cost.serviceCosts().stream().map(ServiceCost::serviceId).toList()));
        assertEquals(List.of(), cost.warnings());
    }

    @Test
    void resolve_hasNoCost_whenNoContainerReportsASpend()
    {
        AssetCost cost = (AssetCost) this.resolver.resolve(asset(), asset().profile(), activity(Set.of(), Map.of()));

        assertEquals(Money.NONE, cost.cost());
        assertEquals(List.of("The sources of asset cluster report no spend: it has no cost"), cost.warnings());
    }

    private static KubernetesActivityData activity(Set<String> serviceIds, Map<String, Money> spend)
    {
        return new KubernetesActivityData(ActivityRegime.MEASURED, serviceIds, RANGE, CPUUsage.nanocores(5e8), Map.of(), Map.of(), PowerDraw.NONE, spend);
    }

    private static Asset asset()
    {
        Asset asset = mock(Asset.class);
        when(asset.identity()).thenReturn(AssetIdentity.of("cluster", "prod", TYPE));
        when(asset.type()).thenReturn(TYPE);
        return asset;
    }
}
