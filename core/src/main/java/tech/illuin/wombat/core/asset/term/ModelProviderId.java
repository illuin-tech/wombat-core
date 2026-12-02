package tech.illuin.wombat.core.asset.term;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Objects;

/**
 * The provider of a model, e.g. {@code anthropic}, as a {@link Term}.
 */
@JsonClassDescription("Provider of a model, as a term: a key, optionally prefixed by its vocabulary (e.g. anthropic, ecologits:anthropic)")
public record ModelProviderId(
    Vocabulary vocabulary,
    String key
) implements Term
{
    public ModelProviderId
    {
        Objects.requireNonNull(vocabulary, "vocabulary cannot be null");
        Objects.requireNonNull(key, "key cannot be null");
        if (key.isBlank())
            throw new IllegalArgumentException("key cannot be blank");
    }

    public static ModelProviderId of(Vocabulary vocabulary, String key)
    {
        return new ModelProviderId(vocabulary, key);
    }

    /**
     * @return the term written {@code value}, see {@link Term}; {@code null} when it is null or blank
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ModelProviderId of(String value)
    {
        if (value == null || value.isBlank())
            return null;
        return new ModelProviderId(Term.vocabularyOf(value), Term.keyOf(value));
    }

    @Override
    public ModelProviderId in(Vocabulary vocabulary)
    {
        return new ModelProviderId(vocabulary, this.key);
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
