package tech.illuin.wombat.core.term;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A term a {@link Referential} knows, with what its vocabulary says about it.
 * <p>
 * Metadata keys are kebab-case and belong to the vocabulary: each module documents the keys its referential gives. Their
 * values are {@link MetadataValue}s, into which a referential converts what its system returns, so that a host stores,
 * shows and compares them as they are.
 *
 * @param term     the term, in the vocabulary of the referential
 * @param name     a name to show, null when the vocabulary gives none
 * @param metadata what the vocabulary says about the term, in the order it says it; empty when it says nothing
 */
public record TermEntry(
    Term term,
    String name,
    Map<String, MetadataValue> metadata
) {
    static final Pattern KEY_PATTERN = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    public TermEntry
    {
        Objects.requireNonNull(term, "term cannot be null");
        Objects.requireNonNull(metadata, "metadata cannot be null");
        for (Map.Entry<String, MetadataValue> entry : metadata.entrySet())
        {
            if (!KEY_PATTERN.matcher(entry.getKey()).matches())
                throw new IllegalArgumentException("metadata key " + entry.getKey() + " is not kebab-case");
            Objects.requireNonNull(entry.getValue(), "metadata value of " + entry.getKey() + " cannot be null");
        }
        metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
    }

    /**
     * @return an entry with neither name nor metadata
     */
    public static TermEntry of(Term term)
    {
        return new TermEntry(term, null, Map.of());
    }
}
