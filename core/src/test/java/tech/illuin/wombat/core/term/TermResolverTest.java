package tech.illuin.wombat.core.term;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.TermResolution.Match;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TermResolverTest
{
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");

    @Test
    void direct_givesATermAlreadyInTheVocabularyAsIs()
    {
        ModelId model = ModelId.of("ecologits:claude-sonnet-4-5");

        assertEquals(Optional.of(new TermResolution(TermEntry.of(model), Match.EXACT)), TermResolver.DIRECT.resolve(model, ECOLOGITS));
    }

    @Test
    void direct_resolvesNoTermFromAnotherVocabulary()
    {
        assertTrue(TermResolver.DIRECT.resolve(ModelId.of("claude-sonnet-4-5"), ECOLOGITS).isEmpty());
        assertTrue(TermResolver.DIRECT.resolve(ModelId.of("anthropic:claude-sonnet-4-5"), ECOLOGITS).isEmpty());
    }

    @Test
    void resolution_takesARelation_forAnApproximationOnly()
    {
        TermEntry snapshot = TermEntry.of(ModelId.of("ecologits:claude-sonnet-4-5-20250929"));

        assertEquals(VariantRelation.SNAPSHOT, TermResolution.approximated(snapshot, VariantRelation.SNAPSHOT).relation());
        assertThrows(IllegalArgumentException.class, () -> new TermResolution(snapshot, Match.APPROXIMATED));
        assertThrows(IllegalArgumentException.class, () -> new TermResolution(snapshot, Match.TRANSLATED, VariantRelation.SNAPSHOT));
    }

    @Test
    void neighbours_areTheTermAlone_byDefault()
    {
        ModelId model = ModelId.of("ecologits:claude-sonnet-4-5");
        TermEntry entry = new TermEntry(model, "Claude Sonnet 4.5", Map.of());
        TermResolver listing = new TermResolver()
        {
            @Override
            public Optional<TermResolution> resolve(Term term, Vocabulary target)
            {
                return DIRECT.resolve(term, target);
            }

            @Override
            public Optional<TermEntry> entry(Term term)
            {
                return term.equals(model) ? Optional.of(entry) : Optional.empty();
            }
        };

        assertEquals(List.of(new TermResolution(entry, Match.EXACT)), listing.neighbours(model).toList());
        assertEquals(List.of(new TermResolution(TermEntry.of(ModelId.of("hf:Qwen/Qwen3-32B")), Match.EXACT)), TermResolver.DIRECT.neighbours(ModelId.of("hf:Qwen/Qwen3-32B")).toList());
    }

    @Test
    void referential_rejectsATermOfAnotherVocabulary()
    {
        assertThrows(IllegalArgumentException.class, () -> Referential.of(ECOLOGITS, () -> ModelId.of("anthropic:claude-sonnet-4-5")));
    }
}
