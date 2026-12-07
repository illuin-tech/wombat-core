package tech.illuin.wombat.core.term;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TermTest
{
    private final ObjectMapper objectMapper = new ObjectMapper();

    @ParameterizedTest(name = "{0} is the key {2} in {1}")
    @CsvSource(delimiter = '|', value = {
        "anthropic | wombat | anthropic",
        "wombat:anthropic | wombat | anthropic",
        "hf:Qwen/Qwen3-32B | hf | Qwen/Qwen3-32B",
        /* The dots rule out a prefix: a Bedrock id is a key as a whole */
        "anthropic.claude-3-5-sonnet-20240620-v1:0 | wombat | anthropic.claude-3-5-sonnet-20240620-v1:0",
        /* Shaped like a prefix, so read as one, without knowing whether llama3 is a vocabulary */
        "llama3:8b | llama3 | 8b",
        "wombat:llama3:8b | wombat | llama3:8b",
        "Gemini:pro | wombat | Gemini:pro",
        ":pro | wombat | :pro",
    })
    void of_readsTheVocabularyAndTheKey(String value, String vocabulary, String key)
    {
        ModelId model = ModelId.of(value);

        assertEquals(Vocabulary.of(vocabulary), model.vocabulary());
        assertEquals(key, model.key());
    }

    @ParameterizedTest(name = "{0} is written {1}")
    @CsvSource(delimiter = '|', value = {
        "anthropic | wombat:anthropic",
        "wombat:anthropic | wombat:anthropic",
        "hf:Qwen/Qwen3-32B | hf:Qwen/Qwen3-32B",
        "anthropic.claude-3-5-sonnet-20240620-v1:0 | wombat:anthropic.claude-3-5-sonnet-20240620-v1:0",
        "llama3:8b | llama3:8b",
        "wombat:llama3:8b | wombat:llama3:8b",
        "Gemini:pro | wombat:Gemini:pro",
    })
    void value_writesWhatReadsBackAsTheSameTerm(String value, String written)
    {
        ModelId model = ModelId.of(value);

        assertEquals(written, model.value());
        assertEquals(model, ModelId.of(model.value()));
    }

    @Test
    void value_writesAWombatTermWithItsPrefix_whateverItsKey()
    {
        assertEquals("wombat:hf:Qwen/Qwen3-32B", ModelId.of(Vocabulary.WOMBAT, "hf:Qwen/Qwen3-32B").value());
        assertEquals("wombat:Qwen/Qwen3-32B", ModelId.of(Vocabulary.WOMBAT, "Qwen/Qwen3-32B").value());
    }

    @Test
    void in_keepsTheKeyAndTheType()
    {
        ModelProviderId provider = ModelProviderId.of("anthropic").in(Vocabulary.of("ecologits"));

        assertEquals(ModelProviderId.of("ecologits:anthropic"), provider);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void of_readsNoTermOutOfANullOrBlankValue(String value)
    {
        assertNull(ModelId.of(value));
        assertNull(ModelProviderId.of(value));
    }

    @Test
    void of_rejectsABlankKey()
    {
        assertThrows(IllegalArgumentException.class, () -> ModelId.of("hf:"));
        assertThrows(IllegalArgumentException.class, () -> ModelId.of(Vocabulary.WOMBAT, " "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Hf", "1hf", "h f", "hf:x", "hf_hub"})
    void vocabulary_rejectsAnInvalidPrefix(String prefix)
    {
        assertThrows(IllegalArgumentException.class, () -> Vocabulary.of(prefix));
    }

    @Test
    void json_writesAndReadsTheTermAsWritten() throws JsonProcessingException
    {
        ModelId model = ModelId.of("hf:Qwen/Qwen3-32B");
        ModelProviderId provider = ModelProviderId.of("anthropic");

        assertEquals("\"hf:Qwen/Qwen3-32B\"", this.objectMapper.writeValueAsString(model));
        assertEquals("\"wombat:anthropic\"", this.objectMapper.writeValueAsString(provider));
        assertEquals(model, this.objectMapper.readValue("\"hf:Qwen/Qwen3-32B\"", ModelId.class));
        assertEquals(provider, this.objectMapper.readValue("\"anthropic\"", ModelProviderId.class));
    }
}
