package tech.illuin.wombat.core.term;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A set of names some system gives to things, e.g. the model ids of a vendor's API or the providers EcoLogits knows,
 * identified by the prefix of its {@link Term terms}.
 * <p>
 * A module declares the vocabulary it speaks through its {@link Referential}. Reading a term needs no such declaration:
 * a vocabulary nobody declared is read like any other.
 */
public record Vocabulary(@JsonValue String prefix)
{
    static final Pattern PREFIX_PATTERN = Pattern.compile("[a-z][a-z0-9-]*");

    /** The vocabulary of Wombat itself, which a term belongs to when it names none. */
    public static final Vocabulary WOMBAT = new Vocabulary("wombat");

    public Vocabulary
    {
        Objects.requireNonNull(prefix, "prefix cannot be null");
        if (!PREFIX_PATTERN.matcher(prefix).matches())
            throw new IllegalArgumentException("prefix must match " + PREFIX_PATTERN.pattern() + ", got: " + prefix);
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static Vocabulary of(String prefix)
    {
        return new Vocabulary(prefix);
    }

    @Override
    public String toString()
    {
        return this.prefix;
    }
}
