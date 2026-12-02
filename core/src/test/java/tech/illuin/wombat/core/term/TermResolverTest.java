package tech.illuin.wombat.core.term;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.TermResolution.Match;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TermResolverTest
{
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");

    @Test
    void direct_givesATermAlreadyInTheVocabularyAsIs()
    {
        ModelId model = ModelId.of("ecologits:claude-sonnet-4-5");

        assertEquals(new TermResolution(model, Match.EXACT), TermResolver.DIRECT.resolve(model, ECOLOGITS));
    }

    @Test
    void direct_carriesTheKeyOfATermFromAnotherVocabulary()
    {
        TermResolution fromWombat = TermResolver.DIRECT.resolve(ModelId.of("claude-sonnet-4-5"), ECOLOGITS);
        TermResolution fromAnthropic = TermResolver.DIRECT.resolve(ModelId.of("anthropic:claude-sonnet-4-5"), ECOLOGITS);

        assertEquals(new TermResolution(ModelId.of("ecologits:claude-sonnet-4-5"), Match.GUESSED), fromWombat);
        assertEquals(new TermResolution(ModelId.of("ecologits:claude-sonnet-4-5"), Match.GUESSED), fromAnthropic);
    }

    @Test
    void referential_rejectsATermOfAnotherVocabulary()
    {
        assertThrows(IllegalArgumentException.class, () -> new Referential(ECOLOGITS, List.of(ModelId.of("anthropic:claude-sonnet-4-5"))));
    }
}
