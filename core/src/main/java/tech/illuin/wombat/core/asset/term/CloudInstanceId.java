package tech.illuin.wombat.core.asset.term;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Objects;

/**
 * The instance type of a cloud server, e.g. {@code m5.xlarge}, as a {@link Term}.
 */
@JsonClassDescription("Cloud instance type, as a term: a key, optionally prefixed by its vocabulary (e.g. m5.xlarge, n2-standard-4)")
public record CloudInstanceId(
    Vocabulary vocabulary,
    String key
) implements Term
{
    public CloudInstanceId
    {
        Objects.requireNonNull(vocabulary, "vocabulary cannot be null");
        Objects.requireNonNull(key, "key cannot be null");
        if (key.isBlank())
            throw new IllegalArgumentException("key cannot be blank");
    }

    public static CloudInstanceId of(Vocabulary vocabulary, String key)
    {
        return new CloudInstanceId(vocabulary, key);
    }

    /**
     * @return the term written {@code value}, see {@link Term}; {@code null} when it is null or blank
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CloudInstanceId of(String value)
    {
        if (value == null || value.isBlank())
            return null;
        return new CloudInstanceId(Term.vocabularyOf(value), Term.keyOf(value));
    }

    @Override
    public CloudInstanceId in(Vocabulary vocabulary)
    {
        return new CloudInstanceId(vocabulary, this.key);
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
