package tech.illuin.wombat.module.scaphandre.profile;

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
import tech.illuin.wombat.module.kubernetes_api.profile.InferredBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileInference;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;
import tech.illuin.wombat.module.kubernetes_api.profile.ProfileInferenceException;
import tech.illuin.wombat.module.scaphandre.ScaphandreSettings;
import tech.illuin.wombat.module.scaphandre.ScaphandreBareServerProfile;
import tech.illuin.wombat.module.scaphandre.ScaphandreInferredProfile;
import tech.illuin.wombat.module.scaphandre.ScaphandreModule;
import tech.illuin.wombat.module.scaphandre.ScaphandreServerProfile;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.module.scaphandre.profile.ScaphandreClusterInventoryTest.series;
import static tech.illuin.wombat.module.scaphandre.profile.ScaphandreClusterInventoryTest.vector;

class ScaphandreProfileResolverTest
{
    private static final double GIB = 1024.0 * 1024 * 1024;

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-28T12:00:00Z"));

    @Test
    void resolve_sizesTheNodesAfterTheirCapacity() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(96, 256 * GIB);

        InferredBareServerProfile profile = assertInstanceOf(InferredBareServerProfile.class, ProfileResolution.resolveNow(this.resolver(client), asset(new ScaphandreInferredProfile(Country.FRANCE, null))));

        assertEquals(new BareServerProfile.CPU(1, 48, 2, null), profile.cpu());
        assertEquals(new BareServerProfile.RAM(1, 256), profile.ram());
        assertEquals(Country.FRANCE, profile.location());
        assertEquals(KubernetesProfileOrigin.NODES, profile.origin());
    }

    @Test
    void resolve_failsWithoutKubeStateMetrics()
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(anyString())).thenReturn(vector());
        ScaphandreProfileResolver resolver = this.resolver(client);
        Asset asset = asset(ScaphandreInferredProfile.DEFAULT);

        assertThrows(ProfileInferenceException.class, () -> ProfileResolution.resolveNow(resolver, asset));
    }

    @Test
    void resolve_keepsTheInferredProfileForItsTtl() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(96, 256 * GIB);
        ScaphandreProfileResolver resolver = this.resolver(client);
        Asset asset = asset(ScaphandreInferredProfile.DEFAULT);

        AssetProfile first = ProfileResolution.resolveNow(resolver, asset);
        assertSame(first, ProfileResolution.resolveNow(resolver, asset));
        verify(client, times(1)).query(anyString());

        this.now.set(this.now.get().plus(Duration.ofHours(2)));
        ProfileResolution.resolveNow(resolver, asset);
        verify(client, times(2)).query(anyString());
    }

    @Test
    void resolve_returnsADeclaredProfileAsIs() throws WombatEvaluationException
    {
        PrometheusClient client = mock(PrometheusClient.class);
        ScaphandreServerProfile declared = new ScaphandreBareServerProfile(Country.FRANCE, Lifetime.ofYears(5), new BareServerProfile.CPU(2, 24, 2, null), new BareServerProfile.RAM(8, 32), null, null, null);

        assertSame(declared, ProfileResolution.resolveNow(this.resolver(client), asset(declared)));
        verifyNoInteractions(client);
    }

    private ScaphandreProfileResolver resolver(PrometheusClient client)
    {
        Clock clock = new Clock()
        {
            @Override
            public ZoneOffset getZone()
            {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone)
            {
                return this;
            }

            @Override
            public Instant instant()
            {
                return ScaphandreProfileResolverTest.this.now.get();
            }
        };
        return new ScaphandreProfileResolver(new ScaphandreClusterInventory(client, null), new KubernetesProfileInference(), Duration.ofHours(1), clock, TestVersions.ANY);
    }

    /* One node, as kube-state-metrics exports its capacity */
    private static PrometheusClient prometheus(double cpu, double memoryBytes)
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(anyString())).thenReturn(vector(series(cpu, "node", "n1", "resource", "cpu"), series(memoryBytes, "node", "n1", "resource", "memory")));
        return client;
    }

    private static Asset asset(ScaphandreServerProfile profile)
    {
        return Asset.of(AssetIdentity.of("cluster", "prod", ScaphandreModule.TYPE), ScaphandreModule.TYPE, profile, new ScaphandreSettings("http://prometheus", null, null, null, null, null, null, Period.ZERO));
    }
}
