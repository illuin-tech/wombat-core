package tech.illuin.wombat.core.asset.profile.recorded;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;

import java.util.Optional;

/**
 * The neutral form an inferred server profile is recorded in, whatever module inferred it: what its evaluation reads
 * (the hardware, location, lifespan and node count), its origin and its warnings. It is read back as a core record, so
 * that a recorded profile stays readable when the module that inferred it changes its classes or is gone; what a module
 * keeps beyond it is lost, unless the module records its profiles in a format of its own (see
 * {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver#record(AssetProfile)}).
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "shape")
@JsonSubTypes({
    @JsonSubTypes.Type(value = RecordedCloudServerProfile.class, name = "cloud"),
    @JsonSubTypes.Type(value = RecordedBareServerProfile.class, name = "bare")
})
public sealed interface RecordedServerProfile extends InferredProfile, AssetProfile permits RecordedCloudServerProfile, RecordedBareServerProfile
{
    /** The format of the neutral form: a change of it gets a new name, the former ones still read. */
    String FORMAT = "wombat.server.v1";

    @Override
    RecordedOrigin origin();

    /**
     * @return {@code profile} in the neutral form; empty when it is not an inferred server profile
     */
    static Optional<RecordedServerProfile> of(AssetProfile profile)
    {
        if (!(profile instanceof InferredProfile inferred))
            return Optional.empty();
        RecordedOrigin origin = RecordedOrigin.of(inferred.origin());
        return switch (profile)
        {
            case CloudServerProfile cloud -> Optional.of(new RecordedCloudServerProfile(
                cloud.provider(), cloud.instanceType(), cloud.location(), cloud.lifespan(), cloud.nodeCount(), origin, inferred.warnings()
            ));
            case BareServerProfile bare -> Optional.of(new RecordedBareServerProfile(
                bare.location(), bare.lifespan(), bare.cpu(), bare.ram(), bare.ssd(), bare.hdd(), bare.gpu(), bare.nodeCount(), origin, inferred.warnings()
            ));
            default -> Optional.empty();
        };
    }

    /**
     * @return {@code profile} recorded in the neutral form; empty when it is not an inferred server profile
     */
    static Optional<RecordedProfile> record(AssetProfile profile)
    {
        return of(profile).flatMap(RecordedServerProfile::write).map(payload -> new RecordedProfile(FORMAT, payload));
    }

    /**
     * @return the profile {@code recorded} holds; empty when it is not in the neutral form, or cannot be read
     */
    static Optional<AssetProfile> restore(RecordedProfile recorded)
    {
        if (!FORMAT.equals(recorded.format()))
            return Optional.empty();
        return Mapper.read(recorded.payload());
    }

    private static Optional<String> write(RecordedServerProfile profile)
    {
        return Mapper.write(profile);
    }

    /* The mapper of the neutral form, tolerant of the properties a later form may add */
    final class Mapper
    {
        private static final JsonMapper MAPPER = JsonMapper.builder()
            .findAndAddModules()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

        private Mapper() {}

        static Optional<String> write(RecordedServerProfile profile)
        {
            try {
                return Optional.of(MAPPER.writerFor(RecordedServerProfile.class).writeValueAsString(profile));
            }
            catch (JsonProcessingException e) {
                return Optional.empty();
            }
        }

        static Optional<AssetProfile> read(String payload)
        {
            try {
                return Optional.of(MAPPER.readValue(payload, RecordedServerProfile.class));
            }
            catch (JsonProcessingException e) {
                return Optional.empty();
            }
        }
    }
}
