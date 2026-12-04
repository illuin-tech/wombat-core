package tech.illuin.wombat.core.term.glossary;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.term.glossary.Glossary.Models;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlossaryTest
{
    @Test
    void choice_isTheOneASourcesValueNames_byItsKeyOrAnAlias_whateverTheCase()
    {
        assertEquals(Optional.of(Quantization.AWQ), Models.QUANTIZATION.choice("AWQ"));
        assertEquals(Optional.of(Quantization.GPTQ), Models.QUANTIZATION.choice("gptq_marlin"));
        assertEquals(Optional.of(Quantization.MODELOPT), Models.QUANTIZATION.choice("modelopt_fp4"));
        assertEquals(Optional.of(Modality.PDF), Models.INPUT_MODALITIES.choice("file"));
    }

    @Test
    void choice_isNone_forAValueOutsideTheChoices_orAKeyWithout()
    {
        assertEquals(Optional.empty(), Models.QUANTIZATION.choice("int3"));
        assertEquals(Optional.empty(), Models.FAMILY.choice("claude-opus"));
    }

    @Test
    void choices_nameEachValueOnce()
    {
        for (Models chapter : Models.values())
        {
            long names = chapter.choices().stream().flatMap(choice -> Stream.concat(Stream.of(choice.key()), choice.aliases().stream())).count();
            long distinct = chapter.choices().stream().flatMap(choice -> Stream.concat(Stream.of(choice.key()), choice.aliases().stream())).map(String::toLowerCase).distinct().count();
            assertEquals(names, distinct, chapter.key());
        }
        assertEquals(Arrays.asList(Quantization.values()), Models.QUANTIZATION.choices());
    }
}
