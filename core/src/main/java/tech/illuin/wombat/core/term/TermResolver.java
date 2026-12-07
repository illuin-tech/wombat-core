package tech.illuin.wombat.core.term;

import tech.illuin.wombat.core.term.TermResolution.Match;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Translates terms between vocabularies, for the components that call a system with a vocabulary of its own, and tells
 * what a vocabulary says about a term.
 * <p>
 * A resolution always gives a term in the requested vocabulary; its {@link Match} says how much it can be trusted. The
 * system called may still not know the term. The host decides how the entries of the referentials are listed and kept.
 */
public interface TermResolver
{
    /**
     * Knows no equivalence: a term already in the vocabulary is {@link Match#EXACT}, any other keeps its key and is
     * {@link Match#GUESSED}.
     */
    TermResolver DIRECT = (term, target) -> term.vocabulary().equals(target)
        ? new TermResolution(term, Match.EXACT)
        : new TermResolution(term.in(target), Match.GUESSED);

    TermResolution resolve(Term term, Vocabulary target);

    /**
     * @return the entry the referential of {@code term}'s vocabulary gives for it, empty when none does; none by default
     */
    default Optional<TermEntry> entry(Term term)
    {
        return Optional.empty();
    }

    /**
     * Gives what the host knows to name the same model or thing as {@code term} in every vocabulary, e.g. so that a
     * component that needs a price picks, among them, one whose entry has it. Resolve rather than search these when a
     * single term of one vocabulary is needed.
     *
     * @return {@code term} itself as {@link Match#EXACT} first, then its equivalents; the term alone by default
     */
    default List<Equivalent> equivalents(Term term)
    {
        return List.of(new Equivalent(this.entry(term).orElseGet(() -> TermEntry.of(term)), Match.EXACT, null));
    }

    /**
     * @param entry    the equivalent term, with what its vocabulary says of it
     * @param match    {@link Match#EXACT} for the term itself, {@link Match#TRANSLATED} for the same thing,
     *                 {@link Match#APPROXIMATED} for a variant of it or the model of a variant
     * @param relation for {@link Match#APPROXIMATED}, the variant relation crossed; null otherwise
     */
    record Equivalent(
        TermEntry entry,
        Match match,
        VariantRelation relation
    ) {
        public Equivalent
        {
            Objects.requireNonNull(entry, "entry cannot be null");
            Objects.requireNonNull(match, "match cannot be null");
        }
    }
}
