package tech.illuin.wombat.core.term;

/**
 * A constant standing for a term, e.g. an enum of the names a system takes: code refers to the constant rather than to
 * the term as written.
 */
public interface KnownTerm
{
    Term term();

    /**
     * @return the term with what its vocabulary says about it, for a {@link Referential}; bare by default
     */
    default TermEntry entry()
    {
        return TermEntry.of(this.term());
    }
}
