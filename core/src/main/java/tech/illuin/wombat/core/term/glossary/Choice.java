package tech.illuin.wombat.core.term.glossary;

import tech.illuin.wombat.core.term.MetadataValue;

/**
 * One of the values a key takes. A referential whose source names it otherwise translates that name into it.
 */
public interface Choice
{
    String key();

    String description();

    /** The metadata value writing it. */
    default MetadataValue text()
    {
        return MetadataValue.text(key());
    }
}
