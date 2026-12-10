package tech.illuin.wombat.core.asset.profile;

import java.util.Objects;

/**
 * An inferred profile as a host keeps it: opaque to the host, only the
 * {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} that recorded it reads it back.
 *
 * @param format  how {@code payload} is written, e.g. {@code wombat.server.v1}: a resolver reading a format it no longer
 *                knows tells none, and the profile is inferred as it is now
 * @param payload the profile as {@code format} writes it
 */
public record RecordedProfile(String format, String payload)
{
    public RecordedProfile
    {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(payload, "payload");
    }
}
