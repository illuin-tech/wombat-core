package tech.illuin.wombat.core.term;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Arrays;

/**
 * How a variant relates to the thing it is a variant of, e.g. a dated snapshot of a model, or a provider's offering
 * of it: what a {@link TermResolution} crosses when it approximates a term.
 */
public enum VariantRelation
{
    /** A dated release of the model */
    SNAPSHOT("snapshot", true),
    /** The model served under other conditions, e.g. a free or batch tier with prices of its own */
    TIER("tier", true),
    /** The model as one provider serves it, with that provider's prices */
    OFFERING("offering", true),
    /** The model's weights, quantized */
    QUANTIZED("quantized", false),
    /** The model's weights, packaged for another framework */
    PACKAGING("packaging", true),
    /** A provider's hosting product, e.g. Amazon Bedrock of Amazon */
    PRODUCT("product", false),
    ;

    private final String key;
    private final boolean sameWeights;

    VariantRelation(String key, boolean sameWeights)
    {
        this.key = key;
        this.sameWeights = sameWeights;
    }

    @JsonValue
    public String key()
    {
        return this.key;
    }

    /**
     * @return whether the variant runs the very weights of its model, so that what depends on the weights alone, e.g.
     *         an impact estimation, holds for both
     */
    public boolean sameWeights()
    {
        return this.sameWeights;
    }

    /**
     * @return the relation written {@code key}, e.g. {@code snapshot}
     * @throws IllegalArgumentException when no relation is written so
     */
    @JsonCreator
    public static VariantRelation of(String key)
    {
        return Arrays.stream(values())
            .filter(relation -> relation.key.equals(key))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("not a variant relation: " + key));
    }
}
