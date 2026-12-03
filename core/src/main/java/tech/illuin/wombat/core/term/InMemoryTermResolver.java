package tech.illuin.wombat.core.term;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A {@link TermResolver} holding in memory the entries of the referentials it is fed, e.g. those of
 * {@link tech.illuin.wombat.core.WombatCore#referentials()}. It translates as {@link TermResolver#DIRECT} does.
 */
public final class InMemoryTermResolver implements TermResolver
{
    /* By vocabulary, so that a referential failing to list keeps what it listed before */
    private final Map<Vocabulary, Map<Term, TermEntry>> entries;

    private static final Logger logger = LoggerFactory.getLogger(InMemoryTermResolver.class);

    public InMemoryTermResolver()
    {
        this.entries = new ConcurrentHashMap<>();
    }

    /**
     * Lists the entries of {@code referentials}, in place of those each listed before. A referential failing to list
     * keeps the entries it listed last.
     *
     * @return this resolver
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public InMemoryTermResolver feed(Collection<Referential> referentials)
    {
        for (Referential referential : referentials)
        {
            try {
                Map<Term, TermEntry> listed = new ConcurrentHashMap<>();
                for (TermEntry entry : referential.entries())
                    listed.putIfAbsent(entry.term(), entry);
                this.entries.put(referential.vocabulary(), listed);
            }
            catch (RuntimeException e) {
                logger.warn("Could not list the terms of vocabulary {}, keeping those listed before: {}", referential.vocabulary(), e.getMessage(), e);
            }
        }
        return this;
    }

    @Override
    public TermResolution resolve(Term term, Vocabulary target)
    {
        return DIRECT.resolve(term, target);
    }

    @Override
    public Optional<TermEntry> entry(Term term)
    {
        return Optional.ofNullable(this.entries.getOrDefault(term.vocabulary(), Map.of()).get(term));
    }
}
