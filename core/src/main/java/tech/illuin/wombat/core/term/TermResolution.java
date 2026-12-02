package tech.illuin.wombat.core.term;

import java.util.Objects;

/**
 * @param term  the term, in the vocabulary it was resolved into
 * @param match how the term was obtained
 */
public record TermResolution(
    Term term,
    Match match
) {
    public TermResolution
    {
        Objects.requireNonNull(term, "term cannot be null");
        Objects.requireNonNull(match, "match cannot be null");
    }

    public enum Match
    {
        /** The term was already in the vocabulary. */
        EXACT,
        /** The term was translated from a known equivalent. */
        TRANSLATED,
        /** The term's key was carried over, with nothing saying it names the same thing in the vocabulary. */
        GUESSED,
    }
}
