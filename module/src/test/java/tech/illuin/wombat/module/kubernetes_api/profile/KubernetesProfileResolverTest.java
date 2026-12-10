package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.configuration.NamespacesConfiguration;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.module.AssetVersions;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.module.ProfileResolution;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedServerProfile;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ServerProfile;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KubernetesProfileResolverTest
{
    private static final AssetType TYPE = AssetType.of("tech.illuin", "test", "kubernetes", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
    private static final Hints NO_HINTS = new Hints(null, null);

    private final ClusterInventory inventory = mock(ClusterInventory.class);
    private final KubernetesProfileInference inference = mock(KubernetesProfileInference.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
    private final KubernetesProfileResolver resolver = new KubernetesProfileResolver(
        this.inventory,
        new AssetVersions()
        {
            @Override
            public AssetType type(AssetIdentity identity)
            {
                return TYPE;
            }

            @Override
            public AssetVersion at(AssetIdentity identity, TimeRange range)
            {
                return AssetVersion.of(range, null, new NamespacesConfiguration(Set.of("payments")));
            }
        },
        this.inference,
        Duration.ofHours(1),
        new Clock() {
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
                return KubernetesProfileResolverTest.this.now.get();
            }
        }
    );

    @Test
    void itsInferredProfilesAreRecordedInTheNeutralForm_andReadBack()
    {
        InferredCloudServerProfile inferred = new InferredCloudServerProfile(
            ServerProviderId.of("aws"), CloudInstanceId.of("m5.xlarge"), Country.FRANCE, Lifetime.ofYears(5), 3, KubernetesProfileOrigin.NODES, List.of("mixed nodes")
        );

        RecordedProfile recorded = this.resolver.record(inferred).orElseThrow();
        CloudServerProfile restored = assertInstanceOf(CloudServerProfile.class, this.resolver.restore(recorded).orElseThrow());

        assertEquals(RecordedServerProfile.FORMAT, recorded.format());
        assertEquals(CloudInstanceId.of("m5.xlarge"), restored.instanceType());
        assertEquals(3, restored.nodeCount());
        InferredProfile restoredInferred = assertInstanceOf(InferredProfile.class, restored);
        assertEquals(KubernetesProfileOrigin.NODES.describe(), restoredInferred.origin().describe());
        assertEquals(List.of("mixed nodes"), restoredInferred.warnings());
    }

    @Test
    void keepsADeclaredProfileWithoutInferring() throws WombatEvaluationException
    {
        ServerProfile declared = profile("m5.large");

        assertSame(declared, ProfileResolution.resolveNow(this.resolver, asset(declared)));
        verify(this.inference, times(0)).infer(any(), any(), any());
    }

    @Test
    void keepsTheInferredProfileUntilItExpires() throws WombatEvaluationException
    {
        when(this.inference.infer(any(), any(), any())).thenReturn(profile("m5.large"), profile("m5.xlarge"));

        AssetProfile first = ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS));
        this.now.set(this.now.get().plus(Duration.ofMinutes(59)));
        assertSame(first, ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS)));

        this.now.set(this.now.get().plus(Duration.ofMinutes(2)));
        assertNotSame(first, ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS)));
        verify(this.inference, times(2)).infer(this.inventory, Set.of("payments"), NO_HINTS);
    }

    @Test
    void changedHintsAreInferredAgain() throws WombatEvaluationException
    {
        when(this.inference.infer(any(), any(), any())).thenReturn(profile("m5.large"), profile("m5.xlarge"));

        AssetProfile first = ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS));

        assertNotSame(first, ProfileResolution.resolveNow(this.resolver, asset(new Hints(Country.FRANCE, Lifetime.ofYears(5)))));
    }

    @Test
    void failuresAreNotKept() throws WombatEvaluationException
    {
        ServerProfile profile = profile("m5.large");
        when(this.inference.infer(any(), any(), any()))
            .thenThrow(new ProfileInferenceException("nodes unreadable"))
            .thenReturn(profile);

        assertThrows(ProfileInferenceException.class, () -> ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS)));
        assertSame(profile, ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS)));
    }

    @Test
    void closesItsInventory()
    {
        this.resolver.close();

        verify(this.inventory).close();
    }

    private static ServerProfile profile(String instanceType)
    {
        return new InferredCloudServerProfile(CloudProvider.aws.term(), CloudInstanceId.of(instanceType), Country.FRANCE, Lifetime.ofYears(4), 1, KubernetesProfileOrigin.NODES, List.of());
    }

    private static Asset asset(AssetProfile profile)
    {
        return new Asset() {
            @Override
            public AssetIdentity identity()
            {
                return AssetIdentity.of("cluster", "env", TYPE);
            }

            @Override
            public AssetType type()
            {
                return TYPE;
            }

            @Override
            public AssetProfile profile()
            {
                return profile;
            }
        };
    }

    private record Hints(Country location, Lifetime lifespan) implements InferableServerProfile {}
}
