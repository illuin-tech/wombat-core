package tech.illuin.wombat.module.scaphandre.profile;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.module.ProfileResolution;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileInference;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;
import tech.illuin.wombat.module.kubernetes_api.profile.ProfileInferenceException;
import tech.illuin.wombat.module.scaphandre.ScaphandreSettings;
import tech.illuin.wombat.module.scaphandre.ScaphandreBareServerProfile;
import tech.illuin.wombat.module.scaphandre.ScaphandreInferredProfile;
import tech.illuin.wombat.module.scaphandre.ScaphandreModule;
import tech.illuin.wombat.module.service.prometheus.PrometheusClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.module.scaphandre.profile.ScaphandreClusterInventoryTest.series;
import static tech.illuin.wombat.module.scaphandre.profile.ScaphandreClusterInventoryTest.vector;

class ScaphandreProfileResolverTest
{
    private static final double GIB = 1024.0 * 1024 * 1024;

    @Test
    void resolve_sizesTheNodesAfterTheirCapacity() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(96, 256 * GIB);

        ResolvedProfile resolved = ProfileResolution.resolveNow(this.resolver(client), asset(new ScaphandreInferredProfile(Country.FRANCE, null)));
        ScaphandreBareServerProfile profile = assertInstanceOf(ScaphandreBareServerProfile.class, resolved.profile());

        assertEquals(new BareServerProfile.CPU(1, 48, 2, null), profile.cpu());
        assertEquals(new BareServerProfile.RAM(1, 256), profile.ram());
        assertEquals(Country.FRANCE, profile.location());
        assertEquals(KubernetesProfileOrigin.NODES, resolved.origin());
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
    void resolve_readsPrometheusOnEachCall() throws WombatEvaluationException
    {
        PrometheusClient client = prometheus(96, 256 * GIB);
        ScaphandreProfileResolver resolver = this.resolver(client);
        Asset asset = asset(ScaphandreInferredProfile.DEFAULT);

        assertEquals(ProfileResolution.resolveNow(resolver, asset), ProfileResolution.resolveNow(resolver, asset));
        verify(client, times(2)).query(anyString());
    }

    private ScaphandreProfileResolver resolver(PrometheusClient client)
    {
        return new ScaphandreProfileResolver(new ScaphandreClusterInventory(client, null), new KubernetesProfileInference(false));
    }

    /* One node, as kube-state-metrics exports its capacity */
    private static PrometheusClient prometheus(double cpu, double memoryBytes)
    {
        PrometheusClient client = mock(PrometheusClient.class);
        when(client.query(anyString())).thenReturn(vector(series(cpu, "node", "n1", "resource", "cpu"), series(memoryBytes, "node", "n1", "resource", "memory")));
        return client;
    }

    private static Asset asset(ScaphandreInferredProfile profile)
    {
        return Asset.of(AssetIdentity.of("cluster", "prod", ScaphandreModule.TYPE), ScaphandreModule.TYPE, profile, new ScaphandreSettings("http://prometheus", null, null, null, null, null, null, Period.ZERO));
    }
}
