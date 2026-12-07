package tech.illuin.wombat.core.term;

import java.util.Objects;

/**
 * @param term     the term, in the vocabulary it was resolved into
 * @param match    how the term was obtained
 * @param relation for {@link Match#APPROXIMATED}, the variant relation crossed; null otherwise
 */
public record TermResolution(
    Term term,
    Match match,
    VariantRelation relation
) {
    public TermResolution
    {
        Objects.requireNonNull(term, "term cannot be null");
        Objects.requireNonNull(match, "match cannot be null");
        if ((match == Match.APPROXIMATED) != (relation != null))
            throw new IllegalArgumentException("relation must be given for an approximated match, and only for one");
    }

    public TermResolution(Term term, Match match)
    {
        this(term, match, null);
    }

    /**
     * @return a resolution to {@code term}, a variant of the same model, or the model of a variant, across {@code relation}
     */
    public static TermResolution approximated(Term term, VariantRelation relation)
    {
        return new TermResolution(term, Match.APPROXIMATED, relation);
    }

    public enum Match
    {
        /** The term was already in the vocabulary. */
        EXACT,
        /** The term was translated from a known equivalent. */
        TRANSLATED,
        /**
         * The term names a variant of the same model in the vocabulary, or the model of a variant, e.g. its latest
         * snapshot, or the model a provider's offering serves: the resolution's {@code relation} says which. A component
         * decides by it whether the term serves its purpose: the same weights may do for an impact, not for a price.
         */
        APPROXIMATED,
        /** The term's key was carried over, with nothing saying it names the same thing in the vocabulary. */
        GUESSED,
    }
}
