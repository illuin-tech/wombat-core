package tech.illuin.wombat.core.activity.llm;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The tokens an LLM service handled over a window, counted by {@link TokenKind}. A kind missing from the usage was not
 * measured, which is not the same as a count of 0: a source counts only the kinds it can tell.
 * <p>
 * Usages add up with {@link #plus(TokenUsage)}, which keeps every kind either side measured. A kind one side lacks counts
 * as 0 there, while a kind neither side measured stays missing.
 */
public record TokenUsage(
    @JsonValue Map<TokenKind, Long> counts
) {
    public static final TokenUsage NONE = new TokenUsage(Map.of());

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public TokenUsage
    {
        Objects.requireNonNull(counts, "counts cannot be null");
        Map<TokenKind, Long> copy = new EnumMap<>(TokenKind.class);
        counts.forEach((kind, count) -> copy.put(Objects.requireNonNull(kind, "kind cannot be null"), requirePositiveOrZero(kind, count)));
        /* In declaration order, so that the JSON the host persists is stable */
        counts = Collections.unmodifiableMap(copy);
    }

    public static TokenUsage of(TokenKind kind, long count)
    {
        return new TokenUsage(Map.of(kind, count));
    }

    public static TokenUsage of(Map<TokenKind, Long> counts)
    {
        return new TokenUsage(counts);
    }

    /**
     * @return this usage with {@code kind} counted as {@code count}, in place of any count it had
     */
    public TokenUsage with(TokenKind kind, long count)
    {
        Map<TokenKind, Long> counts = new EnumMap<>(TokenKind.class);
        counts.putAll(this.counts);
        counts.put(kind, count);
        return new TokenUsage(counts);
    }

    /**
     * @return the count of {@code kind}, empty when it was not measured
     */
    public Optional<Long> by(TokenKind kind)
    {
        return Optional.ofNullable(this.counts.get(kind));
    }

    public Set<TokenKind> kinds()
    {
        return this.counts.keySet();
    }

    public boolean isEmpty()
    {
        return this.counts.isEmpty();
    }

    /**
     * @return the sum of both usages, kind by kind, over every kind either one measured
     */
    public TokenUsage plus(TokenUsage other)
    {
        Map<TokenKind, Long> counts = new EnumMap<>(TokenKind.class);
        counts.putAll(this.counts);
        other.counts.forEach((kind, count) -> counts.merge(kind, count, Long::sum));
        return new TokenUsage(counts);
    }

    private static long requirePositiveOrZero(TokenKind kind, Long count)
    {
        Objects.requireNonNull(count, "count cannot be null");
        if (count < 0)
            throw new IllegalArgumentException("count of " + kind + " must be positive or zero, got " + count);
        return count;
    }
}
