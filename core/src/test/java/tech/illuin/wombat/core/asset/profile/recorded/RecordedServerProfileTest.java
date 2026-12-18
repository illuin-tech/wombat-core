package tech.illuin.wombat.core.asset.profile.recorded;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.llm.LLMProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class RecordedServerProfileTest
{
    /* As a host writes and reads it: the neutral form is described with annotations alone */
    private static final ObjectMapper MAPPER = JsonMapper.builderWithJackson2Defaults().build();

    @Test
    void anInferredCloudServerIsReadBackWithItsHardwareOriginAndWarnings()
    {
        ModuleCloud inferred = new ModuleCloud(ServerProviderId.of("aws"), CloudInstanceId.of("m5.xlarge"), Country.FRANCE, Lifetime.ofYears(5), 3, List.of("nodes of mixed sizes"));

        RecordedCloudServerProfile restored = assertInstanceOf(RecordedCloudServerProfile.class, readBack(RecordedServerProfile.of(inferred).orElseThrow()));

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
            RecordedBareServerProfile.class, readBack(RecordedServerProfile.of(inferred).orElseThrow())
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

        assertEquals(Optional.empty(), RecordedServerProfile.of(declared));
        assertEquals(Optional.empty(), RecordedServerProfile.of(new InferredModels()));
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
    record InferredModels() implements LLMProfile, InferredProfile, Profile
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

    private static RecordedServerProfile readBack(RecordedServerProfile profile)
    {
        return MAPPER.readValue(MAPPER.writeValueAsString(profile), RecordedServerProfile.class);
    }
}
