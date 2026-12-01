package tech.illuin.wombat.core.activity.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

class TokenUsageTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void by_givesTheCountOfAMeasuredKind_andNothingForTheOthers()
    {
        TokenUsage usage = TokenUsage.of(INPUT, 5116).with(OUTPUT, 53);

        assertEquals(Optional.of(5116L), usage.by(INPUT));
        assertEquals(Optional.of(53L), usage.by(OUTPUT));
        assertEquals(Optional.empty(), usage.by(CACHED_INPUT));
        assertEquals(Set.of(INPUT, OUTPUT), usage.kinds());
        assertTrue(TokenUsage.NONE.isEmpty());
    }

    @Test
    void of_andWith_buildTheSameUsage()
    {
        assertEquals(TokenUsage.of(Map.of(OUTPUT, 53L, INPUT, 5116L)), TokenUsage.of(INPUT, 5116).with(OUTPUT, 53));
        assertEquals(TokenUsage.of(OUTPUT, 60), TokenUsage.of(OUTPUT, 53).with(OUTPUT, 60));
    }

    @Test
    void plus_sumsEachKind_overEveryKindEitherSideMeasured()
    {
        TokenUsage first = TokenUsage.of(INPUT, 100).with(OUTPUT, 10);
        TokenUsage second = TokenUsage.of(CACHED_INPUT, 20).with(OUTPUT, 5);

        assertEquals(TokenUsage.of(INPUT, 100).with(CACHED_INPUT, 20).with(OUTPUT, 15), first.plus(second));
        assertEquals(first, first.plus(TokenUsage.NONE));
        assertEquals(first, TokenUsage.NONE.plus(first));
        assertTrue(TokenUsage.NONE.plus(TokenUsage.NONE).isEmpty());
    }

    @Test
    void constructor_rejectsNegativeOrMissingCounts()
    {
        assertThrows(IllegalArgumentException.class, () -> TokenUsage.of(OUTPUT, -1));
        assertThrows(NullPointerException.class, () -> TokenUsage.of(Collections.singletonMap(OUTPUT, null)));
    }

    /* The host persists this JSON: an object keyed by kind, in declaration order */
    @Test
    void json_isTheCountsByKind() throws Exception
    {
        TokenUsage usage = TokenUsage.of(OUTPUT, 53).with(INPUT, 5116);

        String json = MAPPER.writeValueAsString(usage);

        assertEquals("{\"INPUT\":5116,\"OUTPUT\":53}", json);
        assertEquals(usage, MAPPER.readValue(json, TokenUsage.class));
    }
}
