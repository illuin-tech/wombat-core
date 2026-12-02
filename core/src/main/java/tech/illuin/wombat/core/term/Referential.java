package tech.illuin.wombat.core.term;

import java.util.Arrays;
import java.util.List;

/**
 * The vocabulary a module speaks, with the terms of it the module knows.
 * <p>
 * Its terms are offered to users as suggestions, and are what the host reconciles across vocabularies. A module builds
 * it through its {@link tech.illuin.wombat.core.module.ReferentialFactory ReferentialFactory}; if it implements
 * {@link AutoCloseable}, it is closed with the core.
 */
public interface Referential
{
    /**
     * @return the vocabulary, which no other module may declare
     */
    Vocabulary vocabulary();

    /**
     * @return the terms the module knows, all in {@link #vocabulary()}; empty when it lists none. It may call the
     *         system the vocabulary comes from, so a caller keeps what it gets rather than calling it on every use
     */
    List<Term> terms();

    /**
     * @param terms the constants standing for the terms the module knows, none when it lists none
     */
    static Referential of(Vocabulary vocabulary, KnownTerm... terms)
    {
        return new StaticReferential(vocabulary, Arrays.stream(terms).map(KnownTerm::term).toList());
    }
}
