package tech.illuin.wombat.core.term;

import tech.illuin.wombat.core.term.TermResolution.Match;

/**
 * Translates terms between vocabularies, for the components that call a system with a vocabulary of its own.
 * <p>
 * A resolution always gives a term in the requested vocabulary; its {@link Match} says how much it can be trusted. The
 * system called may still not know the term.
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
}
