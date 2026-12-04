package tech.illuin.wombat.core.term.glossary;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.term.glossary.Glossary.Models;

import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlossaryTest
{
    @Test
    void choice_isTheOneOfTheKey_whateverTheCase()
    {
        assertEquals(Optional.of(Quantization.AWQ), Models.QUANTIZATION.choice("AWQ"));
        assertEquals(Optional.of(Modality.PDF), Models.INPUT_MODALITIES.choice("pdf"));
    }

    @Test
    void choice_isNone_forAValueOutsideTheChoices_orAKeyWithout()
    {
        assertEquals(Optional.empty(), Models.QUANTIZATION.choice("gptq_marlin"));
        assertEquals(Optional.empty(), Models.FAMILY.choice("claude-opus"));
    }

    @Test
    void choices_haveEachKeyOnce()
    {
        for (Models chapter : Models.values())
        {
            long keys = chapter.choices().size();
            long distinct = chapter.choices().stream().map(choice -> choice.key().toLowerCase()).distinct().count();
            assertEquals(keys, distinct, chapter.key());
        }
        assertEquals(Arrays.asList(Quantization.values()), Models.QUANTIZATION.choices());
    }
}
