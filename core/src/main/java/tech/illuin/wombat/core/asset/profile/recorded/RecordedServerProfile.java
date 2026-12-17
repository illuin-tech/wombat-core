package tech.illuin.wombat.core.asset.profile.recorded;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.CloudServerProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;

import java.util.Optional;

/**
 * The neutral form an inferred server profile is recorded in, whatever module inferred it: what its evaluation reads
 * (the hardware, location, lifespan and node count), its origin and its warnings. It is read back as a core record, so
 * that a recorded profile stays readable when the module that inferred it changes its classes or is gone; what a module
 * keeps beyond it is lost.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "shape")
@JsonSubTypes({
    @JsonSubTypes.Type(value = RecordedCloudServerProfile.class, name = "cloud"),
    @JsonSubTypes.Type(value = RecordedBareServerProfile.class, name = "bare")
})
public sealed interface RecordedServerProfile extends InferredProfile, AssetProfile permits RecordedCloudServerProfile, RecordedBareServerProfile
{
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
}
