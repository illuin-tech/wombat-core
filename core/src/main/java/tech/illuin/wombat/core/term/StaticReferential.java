package tech.illuin.wombat.core.term;

import java.util.List;
import java.util.Objects;

/**
 * A referential whose entries are known upfront.
 */
record StaticReferential(
    Vocabulary vocabulary,
    List<TermEntry> entries
) implements Referential
{
    StaticReferential
    {
        Objects.requireNonNull(vocabulary, "vocabulary cannot be null");
        entries = List.copyOf(entries);
        for (TermEntry entry : entries)
        {
            if (!entry.term().vocabulary().equals(vocabulary))
                throw new IllegalArgumentException("term " + entry.term().value() + " is not in vocabulary " + vocabulary);
        }
    }
}
