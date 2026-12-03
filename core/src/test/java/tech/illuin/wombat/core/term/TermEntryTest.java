package tech.illuin.wombat.core.term;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.items;
import static tech.illuin.wombat.core.term.MetadataValue.numericRange;
import static tech.illuin.wombat.core.term.MetadataValue.text;

class TermEntryTest
{
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");

    @Test
    void of_isBare()
    {
        TermEntry entry = TermEntry.of(ModelId.of(ECOLOGITS, "claude-sonnet-4-5"));

        assertEquals(null, entry.name());
        assertEquals(Map.of(), entry.metadata());
    }

    @Test
    void metadata_keepsTheOrderItWasGivenIn()
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        metadata.put("warnings", items(List.of(text("Architecture not released"))));
        metadata.put("architecture", text("moe"));
        metadata.put("active-parameters", numericRange(new BigDecimal("134e9"), new BigDecimal("400e9"), null));

        TermEntry entry = new TermEntry(ModelId.of(ECOLOGITS, "claude-fable-5"), null, metadata);
        metadata.clear();

        assertEquals(List.of("warnings", "architecture", "active-parameters"), List.copyOf(entry.metadata().keySet()));
        assertThrows(UnsupportedOperationException.class, () -> entry.metadata().put("moving", flag(true)));
    }

    @Test
    void metadata_rejectsAKeyThatIsNotKebabCase()
    {
        ModelId model = ModelId.of(ECOLOGITS, "claude-fable-5");

        assertThrows(IllegalArgumentException.class, () -> new TermEntry(model, null, Map.of("activeParameters", text("134"))));
        assertThrows(IllegalArgumentException.class, () -> new TermEntry(model, null, Map.of("active_parameters", text("134"))));
        assertThrows(IllegalArgumentException.class, () -> new TermEntry(model, null, Map.of("-moving", flag(true))));
    }

    @Test
    void metadata_rejectsANullValue()
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        metadata.put("architecture", null);

        assertThrows(NullPointerException.class, () -> new TermEntry(ModelId.of(ECOLOGITS, "claude-fable-5"), null, metadata));
    }

    @Test
    void referential_takesTheEntriesOfItsKnownTerms()
    {
        Referential referential = Referential.of(ECOLOGITS, Provider.values());

        assertEquals(
            List.of(new TermEntry(ModelId.of(ECOLOGITS, "anthropic"), "Anthropic", Map.of()), TermEntry.of(ModelId.of(ECOLOGITS, "cohere"))),
            referential.entries()
        );
    }

    /** Known terms, one naming its entry and one leaving it bare */
    private enum Provider implements KnownTerm
    {
        anthropic, cohere;

        @Override
        public ModelId term()
        {
            return ModelId.of(ECOLOGITS, this.name());
        }

        @Override
        public TermEntry entry()
        {
            return this == anthropic ? new TermEntry(this.term(), "Anthropic", Map.of()) : KnownTerm.super.entry();
        }
    }
}
