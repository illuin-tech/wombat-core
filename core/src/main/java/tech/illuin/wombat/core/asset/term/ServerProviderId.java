package tech.illuin.wombat.core.asset.term;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Objects;

/**
 * The infrastructure provider of a server, e.g. {@code aws}, as a {@link Term}.
 */
@JsonClassDescription("Infrastructure provider, as a term: a key, optionally prefixed by its vocabulary (e.g. aws, boavizta:aws)")
public record ServerProviderId(
    Vocabulary vocabulary,
    String key
) implements Term
{
    public ServerProviderId
    {
        Objects.requireNonNull(vocabulary, "vocabulary cannot be null");
        Objects.requireNonNull(key, "key cannot be null");
        if (key.isBlank())
            throw new IllegalArgumentException("key cannot be blank");
    }

    public static ServerProviderId of(Vocabulary vocabulary, String key)
    {
        return new ServerProviderId(vocabulary, key);
    }

    /**
     * @return the term written {@code value}, see {@link Term}; {@code null} when it is null or blank
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ServerProviderId of(String value)
    {
        if (value == null || value.isBlank())
            return null;
        return new ServerProviderId(Term.vocabularyOf(value), Term.keyOf(value));
    }

    @Override
    public ServerProviderId in(Vocabulary vocabulary)
    {
        return new ServerProviderId(vocabulary, this.key);
    }

    @JsonValue
    @Override
    public String value()
    {
        return Term.super.value();
    }

    @Override
    public String toString()
    {
        return this.value();
    }
}
