package tech.illuin.wombat.core.asset;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Versioned.Version;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SparseVersionedTest
{
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    /* "a" until 01:00, nothing until 03:00, "b" after */
    private static final SparseVersioned<String> SPARSE = new SparseVersioned<>(List.of(
        new Version<>(TimeRange.between(hours(3), Instant.MAX), "b"),
        new Version<>(TimeRange.between(T0, hours(1)), "a")
    ));

    @Test
    void at_takesTheVersionCoveringTheMiddleOfTheBucket_andNoneInAGap()
    {
        assertEquals(Optional.of("a"), SPARSE.at(bucket(0)));
        assertEquals(Optional.empty(), SPARSE.at(bucket(1)));
        assertEquals(Optional.empty(), SPARSE.at(bucket(2)));
        assertEquals(Optional.of("b"), SPARSE.at(bucket(3)));
    }

    @Test
    void at_takesNone_beforeEveryVersion()
    {
        assertEquals(Optional.empty(), SPARSE.at(new TimeRange(T0.minus(Duration.ofHours(1)), T0)));
    }

    @Test
    void latest_takesTheLastVersion_onlyWhileItIsOpen()
    {
        SparseVersioned<String> ended = new SparseVersioned<>(List.of(new Version<>(TimeRange.between(T0, hours(1)), "a")));

        assertEquals(Optional.of("b"), SPARSE.latest());
        assertEquals(Optional.empty(), ended.latest());
        assertEquals(Optional.empty(), SparseVersioned.empty().latest());
        assertEquals(Optional.of("a"), SparseVersioned.of("a").latest());
    }

    @Test
    void orElse_takesTheBaseWhereThereIsNone()
    {
        Versioned<String> merged = SPARSE.orElse(Versioned.of("base"));

        assertEquals("a", merged.at(bucket(0)));
        assertEquals("base", merged.at(bucket(1)));
        assertEquals("base", merged.at(bucket(2)));
        assertEquals("b", merged.at(bucket(3)));
        assertEquals("b", merged.current());
    }

    @Test
    void orElse_fillsABlank_withEachVersionTheBaseHadOverIt()
    {
        Versioned<String> base = new Versioned<>("y", List.of(
            new Version<>(TimeRange.between(T0, hours(2)), "x"),
            new Version<>(TimeRange.between(hours(2), Instant.MAX), "y")
        ));

        assertEquals(List.of(
            new Version<>(TimeRange.between(T0, hours(1)), "a"),
            new Version<>(TimeRange.between(hours(1), hours(2)), "x"),
            new Version<>(TimeRange.between(hours(2), hours(3)), "y"),
            new Version<>(TimeRange.between(hours(3), Instant.MAX), "b")
        ), SPARSE.orElse(base).versions());
    }

    /* An asset declaring a profile until 02:00, then leaving it to infer: what was declared before is not overridden */
    @Test
    void orElse_keepsTheBaseVersionsBeforeTheFirstOne()
    {
        Versioned<String> declared = new Versioned<>("hints", List.of(
            new Version<>(TimeRange.between(T0, hours(2)), "declared"),
            new Version<>(TimeRange.between(hours(2), Instant.MAX), "hints")
        ));
        SparseVersioned<String> resolved = new SparseVersioned<>(List.of(new Version<>(TimeRange.between(hours(2), Instant.MAX), "resolved")));

        Versioned<String> merged = resolved.orElse(declared);

        assertEquals("declared", merged.at(bucket(1)));
        assertEquals("resolved", merged.at(bucket(2)));
        assertEquals("resolved", merged.at(bucket(3)));
    }

    /* An asset created at 00:45 and first resolved then: the bucket from 00:00 has its middle before either */
    @Test
    void orElse_takesTheFirstVersionBeforeAnyStarts()
    {
        Instant created = T0.plus(Duration.ofMinutes(45));
        Versioned<String> declared = new Versioned<>("hints", List.of(new Version<>(TimeRange.between(created, Instant.MAX), "hints")));
        SparseVersioned<String> resolved = new SparseVersioned<>(List.of(new Version<>(TimeRange.between(created, Instant.MAX), "resolved")));

        assertEquals("resolved", resolved.orElse(declared).at(bucket(0)));
    }

    @Test
    void orElse_tellsTheBasesCurrent_whenTheLastVersionEnded()
    {
        SparseVersioned<String> ended = new SparseVersioned<>(List.of(new Version<>(TimeRange.between(T0, hours(1)), "a")));

        assertEquals("base", ended.orElse(Versioned.of("base")).current());
        assertEquals("base", SparseVersioned.<String>empty().orElse(Versioned.of("base")).at(bucket(0)));
    }

    private static TimeRange bucket(long hour)
    {
        return new TimeRange(hours(hour), hours(hour + 1));
    }

    private static Instant hours(long hours)
    {
        return T0.plus(Duration.ofHours(hours));
    }
}
