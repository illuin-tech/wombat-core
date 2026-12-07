package tech.illuin.wombat.core.term;

/**
 * The name of a thing in a {@link Vocabulary}, e.g. the model {@code Qwen/Qwen3-32B} in the vocabulary {@code hf}.
 * <p>
 * A term is written {@code vocabulary:key}, e.g. {@code hf:Qwen/Qwen3-32B}. A term naming no vocabulary belongs to
 * {@link Vocabulary#WOMBAT}, so {@code abcde} and {@code wombat:abcde} are the same term:
 * <ul>
 *     <li>reading: {@code x:y} is the key {@code y} in the vocabulary {@code x} when {@code x} is a valid prefix,
 *     otherwise the whole string is a key in {@code wombat};</li>
 *     <li>writing: every term is written with its prefix, {@code wombat:abcde} included, so that stored terms read
 *     alike whatever their vocabulary.</li>
 * </ul>
 * Reading needs no knowledge of which vocabularies exist.
 * <p>
 * A term is an identity: it is stored, compared and displayed as written. A component translates it only where it
 * calls a system with a vocabulary of its own, through the {@link TermResolver} of its services.
 */
public interface Term
{
    Vocabulary vocabulary();

    String key();

    /**
     * @return a term of the same type, with the same key, in {@code vocabulary}
     */
    Term in(Vocabulary vocabulary);

    /**
     * @return the term as written, see {@link Term}
     */
    default String value()
    {
        return this.vocabulary().prefix() + ":" + this.key();
    }

    /**
     * @return the vocabulary {@code value} is written in, see {@link Term}
     */
    static Vocabulary vocabularyOf(String value)
    {
        return hasPrefix(value) ? Vocabulary.of(value.substring(0, value.indexOf(':'))) : Vocabulary.WOMBAT;
    }

    /**
     * @return the key {@code value} is written with, see {@link Term}
     */
    static String keyOf(String value)
    {
        return hasPrefix(value) ? value.substring(value.indexOf(':') + 1) : value;
    }

    /**
     * @return whether {@code value} reads as {@code term}: a key found in a configuration, e.g. a service filter's
     *         {@code gpt-4o}, reads as the wombat term {@code wombat:gpt-4o}
     */
    static boolean reads(String value, Term term)
    {
        return vocabularyOf(value).equals(term.vocabulary()) && keyOf(value).equals(term.key());
    }

    private static boolean hasPrefix(String value)
    {
        int colon = value.indexOf(':');
        return colon > 0 && Vocabulary.PREFIX_PATTERN.matcher(value.substring(0, colon)).matches();
    }
}
