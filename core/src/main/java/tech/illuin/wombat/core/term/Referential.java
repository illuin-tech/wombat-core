package tech.illuin.wombat.core.term;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The vocabulary a module speaks, with the terms of it the module knows.
 * <p>
 * Its terms are offered to users as suggestions, and are what the host reconciles across vocabularies.
 *
 * @param vocabulary the vocabulary, which no other module may declare
 * @param terms      the terms the module knows, all in {@code vocabulary}; empty when it lists none
 */
public record Referential(
    Vocabulary vocabulary,
    List<Term> terms
) {
    public Referential
    {
        Objects.requireNonNull(vocabulary, "vocabulary cannot be null");
        terms = terms == null ? List.of() : List.copyOf(terms);
        for (Term term : terms)
        {
            if (!term.vocabulary().equals(vocabulary))
                throw new IllegalArgumentException("term " + term.value() + " is not in vocabulary " + vocabulary);
        }
    }

    /**
     * @param terms the constants standing for the terms the module knows, none when it lists none
     */
    public static Referential of(Vocabulary vocabulary, KnownTerm... terms)
    {
        return new Referential(vocabulary, Arrays.stream(terms).map(KnownTerm::term).toList());
    }
}
