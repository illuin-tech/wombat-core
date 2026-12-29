package tech.illuin.wombat.module.kubernetes_api.profile;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.kubernetes.ServerProfile;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory.Container;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory.Node;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory.Pod;
import tech.illuin.wombat.module.kubernetes_api.profile.ClusterInventory.Quota;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KubernetesProfileInferenceTest
{
    private static final double GB = 1024.0 * 1024.0 * 1024.0;
    private static final Hints NO_HINTS = new Hints(null, null);

    private final KubernetesProfileInference inference = new KubernetesProfileInference();
    private final FakeInventory inventory = new FakeInventory();

    @Test
    void nodesOfAKnownProviderAndInstanceTypeMakeACloudProfile() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(
            awsNode("a", "m5.xlarge"),
            awsNode("b", "m5.xlarge"),
            awsNode("c", "c5.large")
        );

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of("payments"), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPICloudProfile.class, resolved.profile());

        assertEquals(CloudProvider.aws.term(), profile.provider());
        assertEquals(CloudInstanceId.of("m5.xlarge"), profile.instanceType());
        assertSame(Country.WORLD, profile.location());
        assertEquals(Lifetime.ofYears(5), profile.lifespan());
        assertEquals(2, profile.nodeCount());
        assertEquals(KubernetesProfileOrigin.NODES, resolved.origin());
        assertEquals(List.of(
            "No location set and no node tells its cloud region: the world average electricity mix is assumed, which can skew the use-phase impacts by a large factor; set the cluster's country",
            "No lifespan set, 5y is assumed",
            "Nodes are of several kinds, only the most common one is profiled (2 out of 3 nodes)"
        ), resolved.warnings());
        assertEquals(List.of("nodes"), this.inventory.reads);
    }

    @Test
    void nodesOfAKnownInstanceTypeMakeABareServerOfTheirCapacity_whenCloudInstancesAreRuledOut() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(awsNode("a", "m5.metal"), awsNode("b", "m5.metal"));

        ResolvedProfile resolved = new KubernetesProfileInference(false).infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(2, profile.nodeCount());
        assertEquals(KubernetesProfileOrigin.NODES, resolved.origin());
        assertTrue(resolved.warnings().contains("Nodes are m5.metal instances, a bare server of their capacity is assumed"), resolved.warnings().toString());
    }

    @Test
    void userFieldsWinOverInferredOnes() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(awsNode("a", "m5.xlarge"));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), new Hints(Country.GERMANY, Lifetime.ofYears(6)));
        ServerProfile profile = (ServerProfile) resolved.profile();

        assertSame(Country.GERMANY, profile.location());
        assertEquals(Lifetime.ofYears(6), profile.lifespan());
        assertEquals(List.of(), resolved.warnings());
    }

    @Test
    void theNodesCloudRegionTellsTheLocation() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(awsNode("a", "m5.xlarge", "eu-west-3"), awsNode("b", "m5.xlarge", "eu-west-3"));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPICloudProfile.class, resolved.profile());

        assertSame(Country.FRANCE, profile.location());
        assertEquals("No location set, FRA is assumed from the nodes' cloud region", resolved.warnings().getFirst());
        assertEquals(List.of("nodes"), this.inventory.reads);
    }

    @Test
    void nodesAcrossCountriesAreLocatedInTheMostCommonOne() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(
            awsNode("a", "m5.xlarge", "eu-central-1"),
            awsNode("b", "m5.xlarge", "eu-west-3"),
            awsNode("c", "m5.xlarge", "eu-west-3")
        );

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPICloudProfile.class, resolved.profile());

        assertSame(Country.FRANCE, profile.location());
        assertEquals("No location set and the nodes span several countries (DEU, FRA), the most common one, FRA, is assumed", resolved.warnings().getFirst());
    }

    @Test
    void anUnknownRegionFallsBackToTheWorld() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(awsNode("a", "m5.xlarge", "moon-base-1"));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPICloudProfile.class, resolved.profile());

        assertSame(Country.WORLD, profile.location());
        assertTrue(resolved.warnings().getFirst().startsWith("No location set and the nodes' cloud region moon-base-1 is unknown"), resolved.warnings().getFirst());
    }

    @Test
    void aRegionIsLookedUpAmongTheProviderOfTheApiServerWhenTheNodesTellNone() throws ProfileInferenceException
    {
        this.inventory.host = "abc123.c1.gra7.k8s.ovh.net";
        this.inventory.nodes = List.of(new Node("a", "openstack:///a", Map.of(
            "node.kubernetes.io/instance-type", "b3-8",
            "topology.kubernetes.io/region", "GRA7"
        ), new ResourceAmount(2, 8 * GB)));

        ServerProfile profile = (ServerProfile) this.inference.infer(this.inventory, Set.of(), NO_HINTS).profile();

        assertSame(Country.FRANCE, profile.location());
    }

    @Test
    void aRegionNamedByAnotherProviderTellsNoCountry() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(new Node("a", "gce://project/europe-west9-a/a", Map.of(
            "node.kubernetes.io/instance-type", "n2-standard-4",
            "topology.kubernetes.io/region", "eu-west-3"
        ), new ResourceAmount(4, 16 * GB)));

        ServerProfile profile = (ServerProfile) this.inference.infer(this.inventory, Set.of(), NO_HINTS).profile();

        assertSame(Country.WORLD, profile.location());
    }

    @Test
    void theUserLocationWinsOverTheNodesRegion() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(awsNode("a", "m5.xlarge", "eu-west-3"));

        ServerProfile profile = (ServerProfile) this.inference.infer(this.inventory, Set.of(), new Hints(Country.GERMANY, null)).profile();

        assertSame(Country.GERMANY, profile.location());
    }

    @Test
    void nodesOfAnUnknownProviderMakeABareServerOfTheirCapacity() throws ProfileInferenceException
    {
        this.inventory.nodes = List.of(
            new Node("a", "kind://docker/kind/a", Map.of("node.kubernetes.io/instance-type", "k3s"), new ResourceAmount(8, 32 * GB)),
            new Node("b", null, Map.of(), new ResourceAmount(8, 32 * GB))
        );

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(new BareServerProfile.CPU(1, 4, 2, null), profile.cpu());
        assertEquals(new BareServerProfile.RAM(1, 32), profile.ram());
        assertSame(Country.WORLD, profile.location());
        assertEquals(KubernetesProfileOrigin.NODES, resolved.origin());
    }

    @Test
    void theManagedApiServerTellsTheProviderNodesDoNot() throws ProfileInferenceException
    {
        this.inventory.host = "abc.c1.gra9.k8s.ovh.net";
        this.inventory.nodes = List.of(new Node("a", "openstack:///1234", Map.of("node.kubernetes.io/instance-type", "b3-8"), new ResourceAmount(2, 8 * GB)));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPICloudProfile.class, resolved.profile());

        assertEquals(CloudProvider.ovhcloud.term(), profile.provider());
        assertEquals(CloudInstanceId.of("b3-8"), profile.instanceType());
        assertSame(Country.WORLD, profile.location());
    }

    @Test
    void forbiddenNodesFallBackToTheNamespacesQuotas() throws ProfileInferenceException
    {
        this.inventory.host = "abc.gr7.eu-west-3.eks.amazonaws.com";
        this.inventory.nodesForbidden = true;
        this.inventory.quotas.put("payments", List.of(
            new Quota("payments", "compute", Map.of("requests.cpu", 4.0, "requests.memory", 16 * GB, "limits.cpu", 8.0)),
            new Quota("payments", "tighter", Map.of("cpu", 3.0))
        ));
        this.inventory.quotas.put("analytics", List.of(new Quota("analytics", "compute", Map.of("limits.cpu", 2.0, "limits.memory", 4 * GB))));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of("payments", "analytics"), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(5, profile.cpu().vcpu());
        assertEquals(new BareServerProfile.RAM(1, 20), profile.ram());
        assertSame(Country.WORLD, profile.location());
        assertEquals(KubernetesProfileOrigin.RESOURCE_QUOTAS, resolved.origin());
        assertTrue(this.inventory.reads.stream().noneMatch("pods"::equals));
    }

    @Test
    void aMissingMemoryQuotaIsEstimatedFromTheCpuOne() throws ProfileInferenceException
    {
        this.inventory.nodesForbidden = true;
        this.inventory.quotas.put("payments", List.of(new Quota("payments", "compute", Map.of("requests.cpu", 2.0))));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of("payments"), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(new BareServerProfile.RAM(1, 8), profile.ram());
        assertTrue(resolved.warnings().contains("No memory quota in namespaces payments, 4 GiB per core is assumed"), resolved.warnings().toString());
        assertTrue(resolved.warnings().contains("Sized after the resource quotas of namespaces payments: a slice of the cluster, not its nodes"), resolved.warnings().toString());
    }

    @Test
    void aNamespaceWithoutCpuQuotaFallsBackToTheContainers() throws ProfileInferenceException
    {
        this.inventory.nodesForbidden = true;
        this.inventory.quotas.put("payments", List.of(new Quota("payments", "compute", Map.of("requests.cpu", 2.0))));
        this.inventory.quotas.put("analytics", List.of(new Quota("analytics", "objects", Map.of("pods", 10.0))));
        this.inventory.pods = List.of(pod("Running", new Container(new ResourceAmount(1.5, 2 * GB), ResourceAmount.ZERO, false)));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of("payments", "analytics"), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(KubernetesProfileOrigin.CONTAINER_REQUESTS, resolved.origin());
        assertEquals(2, profile.cpu().vcpu());
        assertEquals(new BareServerProfile.RAM(1, 2), profile.ram());
    }

    @Test
    void quotasAreSkippedWhenEveryNamespaceIsPolled() throws ProfileInferenceException
    {
        this.inventory.nodesForbidden = true;
        this.inventory.pods = List.of(pod("Running", new Container(new ResourceAmount(3, 4 * GB), ResourceAmount.ZERO, false)));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(KubernetesProfileOrigin.CONTAINER_REQUESTS, resolved.origin());
        assertTrue(this.inventory.reads.stream().noneMatch(read -> read.startsWith("quotas")));
    }

    @Test
    void terminatedPodsAreNotCounted() throws ProfileInferenceException
    {
        this.inventory.nodesForbidden = true;
        this.inventory.pods = List.of(
            pod("Running", new Container(new ResourceAmount(2, 4 * GB), ResourceAmount.ZERO, false)),
            pod("Succeeded", new Container(new ResourceAmount(16, 64 * GB), ResourceAmount.ZERO, false)),
            pod("Failed", new Container(new ResourceAmount(16, 64 * GB), ResourceAmount.ZERO, false))
        );

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(2, profile.cpu().vcpu());
    }

    @Test
    void containersWithoutRequestsAreSizedByTheirLimits() throws ProfileInferenceException
    {
        this.inventory.nodesForbidden = true;
        this.inventory.pods = List.of(pod("Running", new Container(ResourceAmount.ZERO, new ResourceAmount(1, GB), false)));

        ResolvedProfile resolved = this.inference.infer(this.inventory, Set.of(), NO_HINTS);
        var profile = assertInstanceOf(KubernetesAPIBareServerProfile.class, resolved.profile());

        assertEquals(KubernetesProfileOrigin.CONTAINER_LIMITS, resolved.origin());
        assertEquals(new BareServerProfile.CPU(1, 1, 1, null), profile.cpu());
    }

    @Test
    void aPodReservesItsLargestPhasePlusItsOverhead()
    {
        Pod pod = new Pod("ns", "pod", "Running",
            List.of(container(1, 1), container(1, 1)),
            List.of(container(0.5, 4), sidecar(0.5, 1), container(3, 1)),
            new ResourceAmount(0.25, 0)
        );

        ResourceAmount reserved = KubernetesProfileInference.effective(pod, Container::requests);

        // CPU: the last init container with the sidecar (3.5) beats the containers with it (2.5); memory: the first init container (4)
        assertEquals(new ResourceAmount(3.75, 4), reserved);
    }

    @Test
    void failsWithTheReasonOfEachSourceWhenNoneTells()
    {
        this.inventory.nodesForbidden = true;
        this.inventory.podsForbidden = true;

        var e = assertThrows(ProfileInferenceException.class, () -> this.inference.infer(this.inventory, Set.of("payments"), NO_HINTS));

        assertTrue(e.getMessage().contains("nodes unreadable (forbidden)"), e.getMessage());
        assertTrue(e.getMessage().contains("no CPU quota in namespace payments"), e.getMessage());
        assertTrue(e.getMessage().contains("pods unreadable (forbidden)"), e.getMessage());
    }

    private static Node awsNode(String name, String instanceType)
    {
        return new Node(name, "aws:///eu-west-3a/i-" + name, Map.of(
            "node.kubernetes.io/instance-type", instanceType
        ), new ResourceAmount(4, 16 * GB));
    }

    private static Node awsNode(String name, String instanceType, String region)
    {
        return new Node(name, "aws:///" + region + "a/i-" + name, Map.of(
            "node.kubernetes.io/instance-type", instanceType,
            "topology.kubernetes.io/region", region
        ), new ResourceAmount(4, 16 * GB));
    }

    private static Pod pod(String phase, Container container)
    {
        return new Pod("payments", "pod", phase, List.of(container), List.of(), null);
    }

    private static Container container(double cpu, double memory)
    {
        return new Container(new ResourceAmount(cpu, memory), ResourceAmount.ZERO, false);
    }

    private static Container sidecar(double cpu, double memory)
    {
        return new Container(new ResourceAmount(cpu, memory), ResourceAmount.ZERO, true);
    }

    private record Hints(Country location, Lifetime lifespan) implements InferableServerProfile {}

    private static final class FakeInventory implements ClusterInventory
    {
        private List<Node> nodes = List.of();
        private boolean nodesForbidden;
        private final Map<String, List<Quota>> quotas = new HashMap<>();
        private List<Pod> pods = List.of();
        private boolean podsForbidden;
        private String host;
        private final List<String> reads = new ArrayList<>();

        @Override
        public List<Node> nodes() throws InventoryUnavailableException
        {
            this.reads.add("nodes");
            if (this.nodesForbidden)
                throw new InventoryUnavailableException("forbidden");
            return this.nodes;
        }

        @Override
        public List<Quota> quotas(String namespace)
        {
            this.reads.add("quotas/" + namespace);
            return this.quotas.getOrDefault(namespace, List.of());
        }

        @Override
        public List<Pod> pods(Set<String> namespaces) throws InventoryUnavailableException
        {
            this.reads.add("pods");
            if (this.podsForbidden)
                throw new InventoryUnavailableException("forbidden");
            return this.pods;
        }

        @Override
        public Optional<String> apiServerHost()
        {
            return Optional.ofNullable(this.host);
        }

        @Override
        public void close() {}
    }
}
