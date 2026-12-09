package tech.illuin.wombat.core.term;

import java.util.Objects;

/**
 * @param entry    the term, in the vocabulary it was resolved into, with what its vocabulary says of it; bare when its
 *                 vocabulary does not list it
 * @param match    how the term was obtained
 * @param relation for {@link Match#APPROXIMATED}, the variant relation crossed; null otherwise
 */
public record TermResolution(
    TermEntry entry,
    Match match,
    VariantRelation relation
) {
    public TermResolution
    {
        Objects.requireNonNull(entry, "entry cannot be null");
        Objects.requireNonNull(match, "match cannot be null");
        if (match == Match.APPROXIMATED && relation == null)
            throw new IllegalArgumentException("relation cannot be null for an approximated match");
        if (match != Match.APPROXIMATED && relation != null)
            throw new IllegalArgumentException("relation must be null for a match other than approximated, got " + relation);
    }

    public TermResolution(TermEntry entry, Match match)
    {
        this(entry, match, null);
    }

    /**
     * @return a resolution to {@code entry}, a variant of the same model, or the model of a variant, across {@code relation}
     */
    public static TermResolution approximated(TermEntry entry, VariantRelation relation)
    {
        return new TermResolution(entry, Match.APPROXIMATED, relation);
    }

    public Term term()
    {
        return this.entry.term();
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
        /** The vocabulary lists a term under the same key, with nothing saying it names the same thing. */
        GUESSED,
    }
}
