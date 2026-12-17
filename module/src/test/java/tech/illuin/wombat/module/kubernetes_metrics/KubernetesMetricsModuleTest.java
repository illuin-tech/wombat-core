package tech.illuin.wombat.module.kubernetes_metrics;

import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.TestVersions;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.term.TermResolver;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KubernetesMetricsModuleTest
{
    private final KubernetesMetricsModule module = new KubernetesMetricsModule();

    @Test
    void servesTheKubernetesFamilyWithoutAnAssetType()
    {
        assertEquals(ServiceFamily.KUBERNETES_CONTAINER, this.module.type().family());
        assertTrue(this.module.profileClass().isEmpty());
        assertTrue(this.module.source().isEmpty());
    }

    @Test
    void resolvesActivityFromTheMetricStoreInTheServices() throws Exception
    {
        KubernetesMetricResolver metrics = mock(KubernetesMetricResolver.class);
        WombatServices services = new WombatServices(SecretResolver.standard(), new MetricResolvers(metrics, mock(LLMMetricResolver.class)), TermResolver.DIRECT, Map.of())
            .withVersions(TestVersions.ANY);
        Asset asset = mock(Asset.class);
        when(asset.identity()).thenReturn(AssetIdentity.of("k8s", "env", "tech.illuin.wombat-module.kubernetes-api"));
        when(asset.type()).thenReturn(KubernetesAPIModule.TYPE);

        WombatActivityResolver resolver = this.module.activityResolver().orElseThrow().create(services, asset);

        assertTrue(resolver.resolve(TestVersions.identity(asset), asset.profile(), new TimeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(3_600)), null).isEmpty());
        verify(metrics).averageCpuPerBucket(any(), any());
    }
}
