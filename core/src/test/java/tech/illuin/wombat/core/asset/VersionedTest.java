package tech.illuin.wombat.core.asset;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VersionedTest
{
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final TimeRange HOURS = new TimeRange(T0, hours(4), Duration.ofHours(1));
    /* "a" until 01:20, "b" until 02:40, "c" after: a change before a bucket's middle, then one after it */
    private static final Versioned<String> VERSIONED = new Versioned<>("c", List.of(
        new Versioned.Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(160)), Instant.MAX), "c"),
        new Versioned.Version<>(TimeRange.between(T0, T0.plus(Duration.ofMinutes(80))), "a"),
        new Versioned.Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(80)), T0.plus(Duration.ofMinutes(160))), "b")
    ));

    @Test
    void at_takesTheVersionActiveAtTheMiddleOfTheBucket()
    {
        assertEquals("a", VERSIONED.at(bucket(0)));
        assertEquals("b", VERSIONED.at(bucket(1)));
        assertEquals("b", VERSIONED.at(bucket(2)));
        assertEquals("c", VERSIONED.at(bucket(3)));
    }

    @Test
    void at_takesTheFirstVersionBeforeAnyStarts()
    {
        assertEquals("a", VERSIONED.at(new TimeRange(T0.minus(Duration.ofHours(1)), T0)));
    }

    @Test
    void over_alignsTheVersionsOnTheBuckets_keepingEqualNeighboursTogether()
    {
        assertEquals(List.of(
            new Versioned.Version<>(new TimeRange(T0, hours(1), Duration.ofHours(1)), "a"),
            new Versioned.Version<>(new TimeRange(hours(1), hours(3), Duration.ofHours(1)), "b"),
            new Versioned.Version<>(new TimeRange(hours(3), hours(4), Duration.ofHours(1)), "c")
        ), VERSIONED.over(HOURS).toList());
    }

    @Test
    void of_isASingleVersionOverAllTime()
    {
        Versioned<String> single = Versioned.of("x");

        assertEquals("x", single.current());
        assertEquals("x", single.at(bucket(2)));
        assertEquals(List.of(new Versioned.Version<>(HOURS, "x")), single.over(HOURS).toList());
    }

    @Test
    void as_castsEveryVersion_andFailsOnAForeignOne()
    {
        Versioned<CharSequence> sequences = new Versioned<>("x", List.of(new Versioned.Version<>(HOURS, "x")));

        assertEquals("x", sequences.as(String.class).at(bucket(0)));
        assertThrows(ClassCastException.class, () -> sequences.as(StringBuilder.class));
    }

    @Test
    void map_mapsEveryVersion_overTheSameSpans()
    {
        Versioned<String> mapped = VERSIONED.map(String::toUpperCase);

        assertEquals("C", mapped.current());
        assertEquals(List.of("A", "B", "C"), mapped.versions().stream().map(Versioned.Version::value).toList());
        assertEquals(VERSIONED.versions().stream().map(Versioned.Version::range).toList(), mapped.versions().stream().map(Versioned.Version::range).toList());
    }

    private static TimeRange bucket(long hour)
    {
        return new TimeRange(hours(hour), hours(hour + 1), Duration.ofHours(1));
    }

    private static Instant hours(long hours)
    {
        return T0.plus(Duration.ofHours(hours));
    }
}
