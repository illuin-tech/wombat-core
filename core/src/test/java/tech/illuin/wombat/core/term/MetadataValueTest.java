package tech.illuin.wombat.core.term;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.items;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.numericRange;
import static tech.illuin.wombat.core.term.MetadataValue.price;
import static tech.illuin.wombat.core.term.MetadataValue.term;
import static tech.illuin.wombat.core.term.MetadataValue.text;
import static tech.illuin.wombat.core.term.MetadataValue.timeSpan;
import static tech.illuin.wombat.core.term.MetadataValue.timestamp;

class MetadataValueTest
{
    /* Dates and durations as timestamps, the mapper's default: the values are written as strings regardless */
    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules().build();
    /* As a record's field declares it: a map written by its runtime type would lose the type of its values */
    private static final TypeReference<Map<String, MetadataValue>> METADATA = new TypeReference<>() {};

    @Test
    void eachType_isWrittenWithItsName_andReadBackAsItWas() throws JacksonException
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        metadata.put("architecture", text("moe"));
        metadata.put("power", numeric(new BigDecimal("200"), "W"));
        metadata.put("parameters", numericRange(new BigDecimal("70e9"), new BigDecimal("405e9"), null));
        metadata.put("moving", flag(true));
        metadata.put("input-price", price(Money.of(3, "USD")));
        metadata.put("latency", timeSpan(Duration.ofMinutes(5)));
        metadata.put("released", timestamp(Instant.parse("2026-09-29T00:00:00Z")));
        metadata.put("provider", term(ServerProviderId.of(Vocabulary.of("boavizta"), "aws")));
        metadata.put("warnings", items(List.of(text("Architecture not released"))));

        String written = MAPPER.writerFor(METADATA).writeValueAsString(metadata);

        assertEquals(
            "{\"architecture\":{\"type\":\"text\",\"value\":\"moe\"},"
                + "\"power\":{\"type\":\"numeric\",\"value\":200,\"unit\":\"W\"},"
                + "\"parameters\":{\"type\":\"numeric-range\",\"min\":70000000000,\"max\":405000000000,\"unit\":null},"
                + "\"moving\":{\"type\":\"flag\",\"value\":true},"
                + "\"input-price\":{\"type\":\"price\",\"money\":{\"USD\":3.0}},"
                + "\"latency\":{\"type\":\"time-span\",\"value\":\"PT5M\"},"
                + "\"released\":{\"type\":\"timestamp\",\"value\":\"2026-09-29T00:00:00Z\"},"
                + "\"provider\":{\"type\":\"term\",\"term\":\"boavizta:aws\",\"format\":\"server-provider-id\"},"
                + "\"warnings\":{\"type\":\"items\",\"items\":[{\"type\":\"text\",\"value\":\"Architecture not released\"}]}}",
            written
        );
        assertEquals(metadata, MAPPER.readValue(written, METADATA));
    }

    @Test
    void numeric_isEqualToAnotherOfTheSameNumber_whateverItsScale()
    {
        assertEquals(numeric(new BigDecimal("6"), null), numeric(new BigDecimal("6.00"), null));
        assertEquals(numeric(new BigDecimal("6000000000"), null), numeric(new BigDecimal("6e9"), null));
        assertEquals("6000000000", numeric(new BigDecimal("6e9"), null).value().toPlainString());
    }

    @Test
    void numeric_takesLongsAndDoublesAsWritten()
    {
        assertEquals(numeric(new BigDecimal("131072"), null), numeric(131072L, null));
        assertEquals(numeric(new BigDecimal("0.4"), "W"), numeric(0.4, "W"));
        assertEquals(numericRange(new BigDecimal("1.5"), new BigDecimal("3"), null), numericRange(1.5, 3.0, null));
        assertEquals(numericRange(new BigDecimal("70"), new BigDecimal("405"), null), numericRange(70, 405, null));
    }

    @Test
    void numericRange_rejectsAMinGreaterThanItsMax()
    {
        assertThrows(IllegalArgumentException.class, () -> numericRange(BigDecimal.TEN, BigDecimal.ONE, null));
    }

    @Test
    void unit_isNullOnACount_neverBlank()
    {
        assertThrows(IllegalArgumentException.class, () -> numeric(BigDecimal.ONE, " "));
    }

    @Test
    void price_isInOneCurrency()
    {
        assertThrows(IllegalArgumentException.class, () -> price(Money.NONE));
        assertThrows(IllegalArgumentException.class, () -> price(Money.of(1, "USD").plus(Money.of(1, "EUR"))));
    }

    @Test
    void items_areFlat()
    {
        MetadataValue.Items inner = items(List.of(text("a")));

        assertThrows(IllegalArgumentException.class, () -> items(List.of(inner)));
    }
}
