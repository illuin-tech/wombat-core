package tech.illuin.wombat.module.boavizta.connector.model;

import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.KnownTerm;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public enum BoaviztaServerProvider implements KnownTerm
{
    aws, azure, gcp, ovhcloud, scaleway;

    private static final Map<String, BoaviztaServerProvider> index;

    static {
        index = new HashMap<>();
        for (BoaviztaServerProvider p : BoaviztaServerProvider.values())
            index.put(p.name(), p);
    }

    @Override
    public ServerProviderId term()
    {
        return ServerProviderId.of(BoaviztaModule.VOCABULARY, this.name());
    }

    public static Optional<BoaviztaServerProvider> forKey(String key)
    {
        return Optional.ofNullable(index.get(key));
    }
}
