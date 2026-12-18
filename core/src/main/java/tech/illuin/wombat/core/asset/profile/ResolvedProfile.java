package tech.illuin.wombat.core.asset.profile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Objects;

/**
 * A profile an asset is evaluated with, and where it comes from: declared on the asset, or resolved by the
 * {@link tech.illuin.wombat.core.evaluation.WombatProfileResolver} of its module from an {@link InferableProfile}.
 * <p>
 * A host records it in three parts, never as a whole: the profile is one of its module's own, which keeps the type id
 * its module's profile class reads it back with only when it is written as itself.
 *
 * @param profile  one of the module's own profiles, which its profile class reads back
 * @param origin   where the profile comes from, {@link ProfileOrigin#INFERRED} when null
 * @param warnings what the resolution had to assume or leave out, worth telling whoever reads the evaluation
 */
public record ResolvedProfile(
    @NotNull @Valid Profile profile,
    ProfileOrigin origin,
    List<String> warnings
) {
    public ResolvedProfile
    {
        Objects.requireNonNull(profile, "profile cannot be null");
        origin = Objects.requireNonNullElse(origin, ProfileOrigin.INFERRED);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    /**
     * @return {@code profile} as declared on the asset
     */
    public static ResolvedProfile declared(Profile profile)
    {
        return new ResolvedProfile(profile, ProfileOrigin.DECLARED, List.of());
    }
}
