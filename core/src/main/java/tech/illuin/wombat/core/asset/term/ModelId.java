package tech.illuin.wombat.core.asset.term;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Objects;

/**
 * A model, e.g. {@code claude-sonnet-4-5} or {@code hf:Qwen/Qwen3-32B}, as a {@link Term}.
 */
@JsonClassDescription("Model, as a term: a key, optionally prefixed by its vocabulary (e.g. claude-sonnet-4-5, hf:Qwen/Qwen3-32B)")
public record ModelId(
    Vocabulary vocabulary,
    String key
) implements Term
{
    public ModelId
    {
        Objects.requireNonNull(vocabulary, "vocabulary cannot be null");
        Objects.requireNonNull(key, "key cannot be null");
        if (key.isBlank())
            throw new IllegalArgumentException("key cannot be blank");
    }

    public static ModelId of(Vocabulary vocabulary, String key)
    {
        return new ModelId(vocabulary, key);
    }

    /**
     * @return the term written {@code value}, see {@link Term}; {@code null} when it is null or blank
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ModelId of(String value)
    {
        if (value == null || value.isBlank())
            return null;
        return new ModelId(Term.vocabularyOf(value), Term.keyOf(value));
    }

    @Override
    public ModelId in(Vocabulary vocabulary)
    {
        return new ModelId(vocabulary, this.key);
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
