package tech.illuin.wombat.core.asset.profile.recorded;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.LLMProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class RecordedServerProfileTest
{
    @Test
    void anInferredCloudServerIsReadBackWithItsHardwareOriginAndWarnings()
    {
        ModuleCloud inferred = new ModuleCloud(ServerProviderId.of("aws"), CloudInstanceId.of("m5.xlarge"), Country.FRANCE, Lifetime.ofYears(5), 3, List.of("nodes of mixed sizes"));

        RecordedProfile recorded = RecordedServerProfile.record(inferred).orElseThrow();
        RecordedCloudServerProfile restored = assertInstanceOf(RecordedCloudServerProfile.class, RecordedServerProfile.restore(recorded).orElseThrow());

        assertEquals(RecordedServerProfile.FORMAT, recorded.format());
        assertEquals(inferred.provider(), restored.provider());
        assertEquals(inferred.instanceType(), restored.instanceType());
        assertEquals(inferred.location(), restored.location());
        assertEquals(inferred.lifespan(), restored.lifespan());
        assertEquals(3, restored.nodeCount());
        assertEquals(List.of("nodes of mixed sizes"), restored.warnings());
        assertEquals(TestOrigin.FROM_NODES.describe(), restored.origin().describe());
    }

    @Test
    void anInferredBareServerIsReadBackWithItsHardware()
    {
        ModuleBare inferred = new ModuleBare(
            Country.GERMANY, Lifetime.ofYears(6), new BareServerProfile.CPU(2, 24, 2, "Xeon"), new BareServerProfile.RAM(8, 32), null, new BareServerProfile.Disk(2, 1000),
            new BareServerProfile.GPU(1, "A100"), 2
        );

        RecordedBareServerProfile restored = assertInstanceOf(
            RecordedBareServerProfile.class, RecordedServerProfile.restore(RecordedServerProfile.record(inferred).orElseThrow()).orElseThrow()
        );

        assertEquals(inferred.cpu(), restored.cpu());
        assertEquals(inferred.ram(), restored.ram());
        assertEquals(inferred.hdd(), restored.hdd());
        assertEquals(inferred.gpu(), restored.gpu());
        assertEquals(2, restored.nodeCount());
    }

    @Test
    void onlyInferredServerProfilesAreRecorded()
    {
        CloudServerProfile declared = new Declared(ServerProviderId.of("aws"), CloudInstanceId.of("m5.xlarge"), Country.FRANCE, Lifetime.ofYears(5));

        assertEquals(Optional.empty(), RecordedServerProfile.record(declared));
        assertEquals(Optional.empty(), RecordedServerProfile.record(new InferredModels()));
    }

    @Test
    void anotherFormat_orAPayloadThatCannotBeRead_isNotReadBack()
    {
        assertEquals(Optional.empty(), RecordedServerProfile.restore(new RecordedProfile("acme.v1", "{}")));
        assertEquals(Optional.empty(), RecordedServerProfile.restore(new RecordedProfile(RecordedServerProfile.FORMAT, "{\"shape\":")));
    }

    enum TestOrigin implements ProfileOrigin
    {
        FROM_NODES;

        @Override
        public String label()
        {
            return "Inferred from nodes";
        }

        @Override
        public String description()
        {
            return "The hardware of the nodes";
        }
    }

    /** As a module's inferred cloud profile, a class of its own. */
    record ModuleCloud(ServerProviderId provider, CloudInstanceId instanceType, Country location, Lifetime lifespan, int nodeCount, List<String> warnings)
        implements CloudServerProfile, InferredProfile
    {
        @Override
        public ProfileOrigin origin()
        {
            return TestOrigin.FROM_NODES;
        }
    }

    record ModuleBare(Country location, Lifetime lifespan, CPU cpu, RAM ram, Disk ssd, Disk hdd, GPU gpu, int nodeCount) implements BareServerProfile, InferredProfile
    {
        @Override
        public ProfileOrigin origin()
        {
            return TestOrigin.FROM_NODES;
        }

        @Override
        public List<String> warnings()
        {
            return List.of();
        }
    }

    record Declared(ServerProviderId provider, CloudInstanceId instanceType, Country location, Lifetime lifespan) implements CloudServerProfile {}

    /** An inferred profile that is not a server's: it has no neutral form. */
    record InferredModels() implements LLMProfile, InferredProfile, AssetProfile
    {
        @Override
        public ProfileOrigin origin()
        {
            return TestOrigin.FROM_NODES;
        }

        @Override
        public List<String> warnings()
        {
            return List.of();
        }
    }
}
