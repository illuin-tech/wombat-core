package tech.illuin.wombat.core.asset;

import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Versioned.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What an asset had over parts of time only, e.g. the profiles resolved from what it declared: a part no version covers
 * has none, which {@link #orElse(Versioned)} fills from what the asset had then.
 *
 * @param versions ordered and not overlapping, each over its own span, an open one reaching {@link Instant#MAX}
 */
public record SparseVersioned<T>(List<Version<T>> versions)
{
    public SparseVersioned
    {
        Objects.requireNonNull(versions, "versions cannot be null");
        versions = versions.stream()
            .sorted(Comparator.comparing((Version<T> version) -> version.range().start()))
            .toList();
    }

    /** No version at all. */
    public static <T> SparseVersioned<T> empty()
    {
        return new SparseVersioned<>(List.of());
    }

    /** A single version over all time. */
    public static <T> SparseVersioned<T> of(T value)
    {
        return new SparseVersioned<>(List.of(new Version<>(Versioned.ALL_TIME, value)));
    }

    /**
     * @return the version covering the middle of {@code bucket}, empty when none does
     */
    public Optional<T> at(TimeRange bucket)
    {
        return this.covering(Versioned.middle(bucket));
    }

    /**
     * @return the last version while it is still open, empty when there is none or a part without any followed it
     */
    public Optional<T> latest()
    {
        if (this.versions.isEmpty() || !this.versions.getLast().range().end().equals(Instant.MAX))
            return Optional.empty();
        return Optional.of(this.versions.getLast().value());
    }

    /**
     * @return these versions, and those of {@code base} over the parts they don't cover; what the asset has now is the
     *         {@link #latest() latest} of these, else the current one of {@code base}
     */
    public Versioned<T> orElse(Versioned<T> base)
    {
        List<Instant> boundaries = Stream.concat(
                this.versions.stream().flatMap(version -> Stream.of(version.range().start(), version.range().end())),
                base.versions().stream().map(version -> version.range().start())
            )
            .filter(instant -> !instant.equals(Instant.MAX))
            .distinct()
            .sorted()
            .toList();

        List<Version<T>> merged = new ArrayList<>();
        for (int i = 0 ; i < boundaries.size() ; i++)
        {
            Instant start = boundaries.get(i);
            Instant end = i + 1 < boundaries.size() ? boundaries.get(i + 1) : Instant.MAX;
            T value = this.covering(start).orElseGet(() -> base.at(start));
            if (!merged.isEmpty() && Objects.equals(merged.getLast().value(), value))
                merged.set(merged.size() - 1, new Version<>(TimeRange.between(merged.getLast().range().start(), end), value));
            else
                merged.add(new Version<>(TimeRange.between(start, end), value));
        }
        return new Versioned<>(this.latest().orElse(base.current()), merged);
    }

    private Optional<T> covering(Instant instant)
    {
        return this.versions.stream()
            .filter(version -> !instant.isBefore(version.range().start()) && instant.isBefore(version.range().end()))
            .findFirst()
            .map(Version::value);
    }
}
