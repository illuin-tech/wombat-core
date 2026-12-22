package tech.illuin.wombat.core.asset;

import tech.illuin.wombat.core.activity.commons.TimeRange;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * What an asset declared over time, e.g. its profile or its settings: the versions it had over a range, which an
 * evaluator resolves before it calls a resolver, and the one it has now.
 * <p>
 * A part of the range no version covers takes the version before it, or the first one.
 *
 * @param current  the one the asset has now: only for what does not change its figures, e.g. a log line
 * @param versions ordered and not overlapping, each over its own span, from the moment it became active to the moment
 *                 it was replaced: their ranges are not aligned on the buckets of the range an asset is evaluated over
 */
public record Versioned<T>(T current, List<Version<T>> versions)
{
    private static final TimeRange ALL_TIME = TimeRange.between(Instant.MIN, Instant.MAX);

    public Versioned
    {
        Objects.requireNonNull(versions, "versions cannot be null");
        if (versions.isEmpty())
            throw new IllegalArgumentException("versions cannot be empty");
        versions = versions.stream()
            .sorted(Comparator.comparing((Version<T> version) -> version.range().start()))
            .toList();
    }

    /** A single version over all time. */
    public static <T> Versioned<T> of(T value)
    {
        return new Versioned<>(value, List.of(new Version<>(ALL_TIME, value)));
    }

    /**
     * @return the version active at the middle of {@code bucket}
     */
    public T at(TimeRange bucket)
    {
        Instant middle = bucket.start().plus(Duration.between(bucket.start(), bucket.end()).dividedBy(2));
        Version<T> active = this.versions.getFirst();
        for (Version<T> version : this.versions)
        {
            if (version.range().start().isAfter(middle))
                break;
            active = version;
        }
        return active.value();
    }

    /**
     * @return the versions over {@code range}, aligned on its buckets: each bucket takes the version active at its middle,
     *         and consecutive buckets with equal versions are kept together, so that each version's range is a whole
     *         number of buckets a resolver can resolve as is
     */
    public Stream<Version<T>> over(TimeRange range)
    {
        List<Version<T>> aligned = new ArrayList<>();
        Instant start = null;
        Instant end = null;
        T value = null;
        for (TimeRange bucket : range.split())
        {
            T active = this.at(bucket);
            if (start != null && !Objects.equals(active, value))
            {
                aligned.add(new Version<>(new TimeRange(start, end, range.resolution()), value));
                start = null;
            }
            if (start == null)
            {
                start = bucket.start();
                value = active;
            }
            end = bucket.end();
        }
        if (start != null)
            aligned.add(new Version<>(new TimeRange(start, end, range.resolution()), value));
        return aligned.stream();
    }

    /**
     * @return these versions as {@code type}, e.g. a module's own settings class
     * @throws ClassCastException when one of them is not a {@code type}
     */
    public <R extends T> Versioned<R> as(Class<R> type)
    {
        return new Versioned<>(
            this.current == null ? null : type.cast(this.current),
            this.versions.stream()
                .map(version -> new Version<>(version.range(), type.cast(version.value())))
                .toList()
        );
    }

    /**
     * @param range the version's own span, see {@link Versioned#versions()}
     */
    public record Version<T>(TimeRange range, T value)
    {
        public Version
        {
            Objects.requireNonNull(range, "range cannot be null");
        }
    }

}
