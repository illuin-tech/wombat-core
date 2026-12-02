package tech.illuin.wombat.core.term;

import java.util.List;
import java.util.Objects;

/**
 * A referential whose terms are known upfront.
 */
record StaticReferential(
    Vocabulary vocabulary,
    List<Term> terms
) implements Referential
{
    StaticReferential
    {
        Objects.requireNonNull(vocabulary, "vocabulary cannot be null");
        terms = List.copyOf(terms);
        for (Term term : terms)
        {
            if (!term.vocabulary().equals(vocabulary))
                throw new IllegalArgumentException("term " + term.value() + " is not in vocabulary " + vocabulary);
        }
    }
}
