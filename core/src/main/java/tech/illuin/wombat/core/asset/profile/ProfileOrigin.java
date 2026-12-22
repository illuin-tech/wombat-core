package tech.illuin.wombat.core.asset.profile;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Where an evaluated profile comes from: {@link #DECLARED} by the user, or else what the module inferring it read it
 * from, each module defining its own origins (e.g. as an enum implementing this interface), {@link #INFERRED} when it
 * tells none finer.
 * <p>
 * Origins are told apart by their {@link #name()}. They are serialized as a {@link Description}, so that whoever reads
 * an evaluation can show an origin without knowing the module defining it, and read back as a {@link RecordedOrigin}.
 */
public interface ProfileOrigin
{
    /** Declared by the user. */
    ProfileOrigin DECLARED = Core.DECLARED;

    /** Inferred by the asset's module, which tells nothing finer. */
    ProfileOrigin INFERRED = Core.INFERRED;

    String name();

    /**
     * @return a short label for the origin, e.g. "Inferred from nodes"
     */
    String label();

    /**
     * @return what the origin says of the profile, in a sentence
     */
    String description();

    @JsonValue
    default Description describe()
    {
        return new Description(this.name(), this.label(), this.description());
    }

    /**
     * An origin as it is serialized.
     */
    record Description(String name, String label, String description) {}

    enum Core implements ProfileOrigin
    {
        DECLARED("Declared", "The profile is the one declared on the asset"),
        INFERRED("Inferred", "The profile is inferred by the asset's module"),
        ;

        private final String label;
        private final String description;

        Core(String label, String description)
        {
            this.label = label;
            this.description = description;
        }

        @Override
        public String label()
        {
            return this.label;
        }

        @Override
        public String description()
        {
            return this.description;
        }
    }
}
