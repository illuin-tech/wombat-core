package tech.illuin.wombat.core.term;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.TermResolution.Match;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.term.MetadataValue.text;

class InMemoryTermResolverTest
{
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");
    private static final TermEntry DENSE = new TermEntry(ModelId.of(ECOLOGITS, "dense"), null, Map.of("architecture", text("dense")));

    @Test
    void entry_isNone_beforeBeingFed()
    {
        assertTrue(new InMemoryTermResolver().entry(DENSE.term()).isEmpty());
    }

    @Test
    void entry_findsATermByItsTypeAndValue_inTheReferentialsItWasFed()
    {
        InMemoryTermResolver resolver = new InMemoryTermResolver().feed(List.of(referential(ECOLOGITS, List.of(List.of(DENSE)))));

        assertEquals(Optional.of(DENSE), resolver.entry(ModelId.of("ecologits:dense")));
        assertTrue(resolver.entry(ModelProviderId.of("ecologits:dense")).isEmpty());
        assertTrue(resolver.entry(ModelId.of("openrouter:dense")).isEmpty());
    }

    @Test
    void feed_replacesWhatAReferentialListedBefore_andKeepsItWhenTheReferentialFails()
    {
        TermEntry moe = new TermEntry(ModelId.of(ECOLOGITS, "moe"), null, Map.of());
        Referential referential = referential(ECOLOGITS, new ArrayList<>(List.of(List.of(DENSE), List.of(moe))));
        InMemoryTermResolver resolver = new InMemoryTermResolver();

        resolver.feed(List.of(referential)).feed(List.of(referential));
        assertTrue(resolver.entry(DENSE.term()).isEmpty());
        assertEquals(Optional.of(moe), resolver.entry(moe.term()));

        resolver.feed(List.of(referential));
        assertEquals(Optional.of(moe), resolver.entry(moe.term()));
    }

    @Test
    void resolve_givesTheTermListedUnderTheSameKey_asGuessed()
    {
        InMemoryTermResolver resolver = new InMemoryTermResolver().feed(List.of(referential(ECOLOGITS, List.of(List.of(DENSE)))));

        assertEquals(Optional.of(new TermResolution(DENSE, Match.EXACT)), resolver.resolve(DENSE.term(), ECOLOGITS));
        assertEquals(Optional.of(new TermResolution(DENSE, Match.GUESSED)), resolver.resolve(ModelId.of("anthropic:dense"), ECOLOGITS));
        assertTrue(resolver.resolve(ModelId.of("anthropic:sparse"), ECOLOGITS).isEmpty());
    }

    /** A referential listing each of {@code listings} in turn, then failing */
    private static Referential referential(Vocabulary vocabulary, List<List<TermEntry>> listings)
    {
        List<List<TermEntry>> remaining = new ArrayList<>(listings);
        return new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return vocabulary;
            }

            @Override
            public List<TermEntry> entries()
            {
                if (remaining.isEmpty())
                    throw new IllegalStateException(vocabulary + " is down");
                return remaining.removeFirst();
            }
        };
    }
}
