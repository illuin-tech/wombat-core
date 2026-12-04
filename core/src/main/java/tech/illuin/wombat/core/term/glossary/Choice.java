package tech.illuin.wombat.core.term.glossary;

import tech.illuin.wombat.core.term.MetadataValue;

import java.util.List;

/**
 * One of the values a key takes.
 */
public interface Choice
{
    String key();

    String description();

    /** The other names sources give it, e.g. {@code file} for {@code pdf}. */
    default List<String> aliases()
    {
        return List.of();
    }

    /** Whether a source's value names it, by its key or an alias, whatever the case. */
    default boolean names(String value)
    {
        return key().equalsIgnoreCase(value) || aliases().stream().anyMatch(alias -> alias.equalsIgnoreCase(value));
    }

    /** The metadata value writing it. */
    default MetadataValue text()
    {
        return MetadataValue.text(key());
    }
}
