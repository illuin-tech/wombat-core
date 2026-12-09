package tech.illuin.wombat.core.term;

import tech.illuin.wombat.core.term.TermResolution.Match;

import java.util.Optional;
import java.util.stream.Stream;

/**
 * Translates terms between vocabularies, for the components that call a system with a vocabulary of its own, and tells
 * what a vocabulary says about a term.
 * <p>
 * A resolution gives a term in the requested vocabulary, with what that vocabulary says about it; its {@link Match} says
 * how much it can be trusted. The system called may still not know the term. The host decides how the entries of the
 * referentials are listed and kept.
 */
public interface TermResolver
{
    /**
     * Knows no equivalence nor entry: a term already in the vocabulary is {@link Match#EXACT}, any other has no
     * resolution.
     */
    TermResolver DIRECT = (term, target) -> term.vocabulary().equals(target)
        ? Optional.of(new TermResolution(TermEntry.of(term), Match.EXACT))
        : Optional.empty();

    /**
     * @return the term naming {@code term} in {@code target}, empty when none does
     */
    Optional<TermResolution> resolve(Term term, Vocabulary target);

    /**
     * @return the entry the referential of {@code term}'s vocabulary gives for it, empty when none does; none by default
     */
    default Optional<TermEntry> entry(Term term)
    {
        return Optional.empty();
    }

    /**
     * Gives what the host knows around {@code term} in every vocabulary: what names the same model or thing, then what
     * is one link further, e.g. so that a component that needs a price picks, among them, one whose entry has it.
     * Resolve rather than search these when a single term of one vocabulary is needed.
     *
     * @return {@code term} itself as {@link Match#EXACT} first, then its neighbours; the term alone by default
     */
    default Stream<TermResolution> neighbours(Term term)
    {
        return Stream.of(new TermResolution(this.entry(term).orElseGet(() -> TermEntry.of(term)), Match.EXACT));
    }
}
