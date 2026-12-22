package tech.illuin.wombat.module.kubernetes_api.profile;

import tech.illuin.wombat.core.asset.profile.*;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIServiceAccountAuth;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.module.ProfileResolution;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    private final KubernetesProfileResolver resolver = new KubernetesProfileResolver(this.inventory, this.inference);

    @Test
    void infersWithinThePolledNamespaces_onEachCall() throws WombatEvaluationException
    {
        when(this.inference.infer(any(), any(), any())).thenReturn(resolved("m5.large"), resolved("m5.xlarge"));

        assertEquals(resolved("m5.large"), ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS)));
        assertEquals(resolved("m5.xlarge"), ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS)));
        verify(this.inference, times(2)).infer(this.inventory, Set.of("payments"), NO_HINTS);
    }

    @Test
    void failsWhenTheInferenceFails() throws WombatEvaluationException
    {
        when(this.inference.infer(any(), any(), any())).thenThrow(new ProfileInferenceException("nodes unreadable"));

        assertThrows(ProfileInferenceException.class, () -> ProfileResolution.resolveNow(this.resolver, asset(NO_HINTS)));
    }

    @Test
    void closesItsInventory()
    {
        this.resolver.close();

        verify(this.inventory).close();
    }

    private static ResolvedProfile resolved(String instanceType)
    {
        return new ResolvedProfile(
            new KubernetesAPICloudProfile(CloudProvider.aws.term(), CloudInstanceId.of(instanceType), Country.FRANCE, Lifetime.ofYears(4), 1),
            KubernetesProfileOrigin.NODES,
            List.of()
        );
    }

    private static Asset asset(Profile profile)
    {
        return Asset.of(AssetIdentity.of("cluster", "env", TYPE), TYPE, profile, new KubernetesAPISettings(new KubernetesAPIServiceAccountAuth(), Set.of("payments"), Optional.empty(), null));
    }

    private record Hints(Country location, Lifetime lifespan) implements InferableServerProfile {}
}
