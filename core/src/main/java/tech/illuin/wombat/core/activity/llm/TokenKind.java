package tech.illuin.wombat.core.activity.llm;

/**
 * What a token count measures.
 */
public enum TokenKind
{
    /** Every prompt token, read from a cache or not. */
    INPUT,
    /** The prompt tokens read from a cache, which {@link #INPUT} counts as well. */
    CACHED_INPUT,
    /** Every generated token, reasoning included. */
    OUTPUT,
}
