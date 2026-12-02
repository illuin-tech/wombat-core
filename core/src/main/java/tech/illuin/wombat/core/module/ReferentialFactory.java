package tech.illuin.wombat.core.module;

import tech.illuin.wombat.core.term.Referential;

@FunctionalInterface
public interface ReferentialFactory
{
    /**
     * Builds the referential of the module, once per core.
     * <p>
     * Unlike a {@link ProcessorFactory}, it takes no asset: a vocabulary is module-wide, so the referential has the
     * module's settings and the secrets only. Building it must stay cheap, e.g. building a client: the core builds the
     * referentials when it registers the modules, and any call to the system happens in {@link Referential#entries()}.
     */
    Referential create(WombatServices services);
}
