package tech.illuin.wombat.core.term;

import tech.illuin.wombat.core.term.TermResolution.Match;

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
}
