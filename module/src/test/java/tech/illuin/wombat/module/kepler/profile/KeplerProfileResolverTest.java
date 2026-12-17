package tech.illuin.wombat.module.kepler.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.module.TestVersions;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.module.ProfileResolution;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.module.kepler.KeplerSettings;
import tech.illuin.wombat.module.kepler.KeplerBareServerProfile;
import tech.illuin.wombat.module.kepler.KeplerInferredProfile;
import tech.illuin.wombat.module.kepler.KeplerModule;
import tech.illuin.wombat.module.kepler.KeplerServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileInference;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;
import tech.illuin.wombat.module.kubernetes_api.profile.ProfileInferenceException;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;
import tech.illuin.wombat.module.service.prometheus.model.PrometheusQueryResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.module.kepler.profile.KeplerNodeHardwareTest.cpuInfo;
import static tech.illuin.wombat.module.kepler.profile.KeplerNodeHardwareTest.series;
import static tech.illuin.wombat.module.kepler.profile.KeplerNodeHardwareTest.vector;

class KeplerProfileResolverTest
{
    private static final double GIB = 1024.0 * 1024 * 1024;

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-28T12:00:00Z"));

    @Test
    void resolve_sizesTheNodesAfterTheirCapacityAndTellsTheirHardwareFromKepler() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(capacity(), cpuInfo("n1", 2, 24, 2, "Intel(R) Xeon(R) Gold 6342 CPU @ 2.80GHz"));

        KeplerInferredServerProfile profile = assertInstanceOf(KeplerInferredServerProfile.class, ProfileResolution.resolveNow(this.resolver(client), asset(new KeplerInferredProfile(Country.FRANCE, null))));

        assertEquals(new BareServerProfile.CPU(2, 24, 2, "Intel Xeon Gold 6342"), profile.cpu());
        assertEquals(new BareServerProfile.RAM(1, 256), profile.ram());
        assertEquals(Country.FRANCE, profile.location());
        assertEquals(KubernetesProfileInference.DEFAULT_LIFESPAN, profile.lifespan());
        assertEquals(1, profile.nodeCount());
        assertEquals(KubernetesProfileOrigin.NODES, profile.origin());
        assertTrue(profile.warnings().stream().anyMatch(warning -> warning.startsWith("No lifespan set")), profile.warnings().toString());
    }

    /* The 96-vCPU node is profiled from its capacity, but Kepler reads a 16-thread CPU: not the same node */
    @Test
    void resolve_keepsTheCapacitysProcessorsWhenKeplerReadsOtherNodes() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(capacity(), cpuInfo("n2", 1, 8, 2, "AMD EPYC 7543 32-Core Processor"));

        KeplerInferredServerProfile profile = assertInstanceOf(KeplerInferredServerProfile.class, ProfileResolution.resolveNow(this.resolver(client), asset(KeplerInferredProfile.DEFAULT)));

        assertEquals(new BareServerProfile.CPU(1, 48, 2, null), profile.cpu());
        assertEquals(new BareServerProfile.RAM(1, 256), profile.ram());
        assertEquals(KubernetesProfileOrigin.NODES, profile.origin());
        assertTrue(profile.warnings().stream().anyMatch(warning -> warning.startsWith("The CPUs Kepler reads on most nodes (16 logical)")), profile.warnings().toString());
    }

    @Test
    void resolve_assumesTheMemoryWithoutKubeStateMetrics() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(vector(), cpuInfo("n1", 1, 8, 2, "AMD EPYC 7543 32-Core Processor"));

        KeplerInferredServerProfile profile = assertInstanceOf(KeplerInferredServerProfile.class, ProfileResolution.resolveNow(this.resolver(client), asset(KeplerInferredProfile.DEFAULT)));

        assertEquals(new BareServerProfile.CPU(1, 8, 2, "AMD EPYC 7543"), profile.cpu());
        // 16 logical CPUs at 4 GiB each
        assertEquals(new BareServerProfile.RAM(1, 64), profile.ram());
        assertEquals(KeplerProfileOrigin.KEPLER_CPU_INFO, profile.origin());
        assertTrue(profile.warnings().stream().anyMatch(warning -> warning.startsWith("Node capacity unknown")), profile.warnings().toString());
    }

    @Test
    void resolve_failsWhenNeitherKubeStateMetricsNorKeplerTellTheNodes()
    {
        KeplerProfileResolver resolver = this.resolver(prometheus(vector(), vector()));
        Asset asset = asset(KeplerInferredProfile.DEFAULT);

        ProfileInferenceException e = assertThrows(ProfileInferenceException.class, () -> ProfileResolution.resolveNow(resolver, asset));
        assertTrue(e.getMessage().contains("no CPU reported by Kepler"), e.getMessage());
    }

    @Test
    void resolve_keepsTheInferredProfileForItsTtl() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(capacity(), cpuInfo("n1", 2, 24, 2, "Intel Xeon Gold 6342"));
        KeplerProfileResolver resolver = this.resolver(client);
        Asset asset = asset(KeplerInferredProfile.DEFAULT);

        AssetProfile first = ProfileResolution.resolveNow(resolver, asset);
        assertSame(first, ProfileResolution.resolveNow(resolver, asset));
        verify(client, times(1)).query(contains("kepler_node_cpu_info"));

        this.now.set(this.now.get().plus(Duration.ofHours(2)));
        ProfileResolution.resolveNow(resolver, asset);
        verify(client, times(2)).query(contains("kepler_node_cpu_info"));
    }

    @Test
    void resolve_returnsADeclaredProfileAsIs() throws WombatEvaluationException
    {
        PrometheusClient client = mock(PrometheusClient.class);
        KeplerServerProfile declared = new KeplerBareServerProfile(Country.FRANCE, Lifetime.ofYears(5), new BareServerProfile.CPU(2, 24, 2, null), new BareServerProfile.RAM(8, 32), null, null, null);

        assertSame(declared, ProfileResolution.resolveNow(this.resolver(client), asset(declared)));
        verifyNoInteractions(client);
    }

    private KeplerProfileResolver resolver(PrometheusClient client)
    {
        Clock clock = new Clock()
        {
            @Override
            public ZoneOffset getZone()
            {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone)
            {
                return this;
            }

            @Override
            public Instant instant()
            {
                return KeplerProfileResolverTest.this.now.get();
            }
        };
        return new KeplerProfileResolver(client, new KeplerClusterInventory(client, null), null, new KubernetesProfileInference(), Duration.ofHours(1), clock, TestVersions.ANY);
    }

    private static PrometheusClient prometheus(PrometheusQueryResponse capacity, PrometheusQueryResponse cpuInfo)
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(anyString())).thenReturn(vector());
        when(client.query(contains("kube_node_status_capacity"))).thenReturn(capacity);
        when(client.query(contains("kepler_node_cpu_info"))).thenReturn(cpuInfo);
        return client;
    }

    /* One node of 96 logical CPUs and 256 GiB, as kube-state-metrics exports it */
    private static PrometheusQueryResponse capacity()
    {
        return vector(
            series(96, "node", "n1", "resource", "cpu"),
            series(256 * GIB, "node", "n1", "resource", "memory")
        );
    }

    private static Asset asset(KeplerServerProfile profile)
    {
        return Asset.of(AssetIdentity.of("cluster", "prod", KeplerModule.TYPE), KeplerModule.TYPE, profile, new KeplerSettings("http://prometheus", null, null, null, null, null, null, null, Period.ZERO));
    }
}
