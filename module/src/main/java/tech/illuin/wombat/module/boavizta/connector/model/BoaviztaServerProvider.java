package tech.illuin.wombat.module.boavizta.connector.model;

import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.KnownTerm;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public enum BoaviztaServerProvider implements KnownTerm
{
    aws("AWS"),
    azure("Azure"),
    gcp("Google Cloud"),
    ovhcloud("OVHcloud"),
    scaleway("Scaleway"),
    ;

    private final String label;

    private static final Map<String, BoaviztaServerProvider> index;

    static {
        index = new HashMap<>();
        for (BoaviztaServerProvider p : BoaviztaServerProvider.values())
            index.put(p.name(), p);
    }

    BoaviztaServerProvider(String label)
    {
        this.label = label;
    }

    @Override
    public ServerProviderId term()
    {
        return ServerProviderId.of(BoaviztaModule.VOCABULARY, this.name());
    }

    @Override
    public TermEntry entry()
    {
        return new TermEntry(this.term(), this.label, Map.of());
    }

    public static Optional<BoaviztaServerProvider> forKey(String key)
    {
        return Optional.ofNullable(index.get(key));
    }
}
