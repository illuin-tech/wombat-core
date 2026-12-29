package tech.illuin.wombat.module.boavizta.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.core.term.glossary.Glossary.CloudInstances;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClient;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaServerProvider;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static tech.illuin.wombat.core.term.MetadataValue.term;

/**
 * The cloud providers Boavizta takes, named, and the instance types it lists for each of them, with their provider.
 */
public class BoaviztaReferential implements Referential
{
    private final BoaviztaClient client;

    private static final Logger logger = LoggerFactory.getLogger(BoaviztaReferential.class);

    public BoaviztaReferential(BoaviztaClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return BoaviztaModule.VOCABULARY;
    }

    /**
     * @return every provider, each followed by its instance types; a provider whose instance types cannot be listed is
     *         left without
     */
    @Override
    public List<TermEntry> entries()
    {
        Map<Term, TermEntry> entries = new LinkedHashMap<>();
        for (BoaviztaServerProvider provider : BoaviztaServerProvider.values())
        {
            TermEntry entry = provider.entry();
            entries.putIfAbsent(entry.term(), entry);
            Map<String, MetadataValue> metadata = Map.of(CloudInstances.PROVIDER_ID.key(), term(provider.term()));
            this.instanceTypes(provider).forEach(instanceType -> entries.putIfAbsent(instanceType, new TermEntry(instanceType, null, metadata)));
        }
        return List.copyOf(entries.values());
    }

    private List<CloudInstanceId> instanceTypes(BoaviztaServerProvider provider)
    {
        try {
            List<String> instanceTypes = this.client.getAllInstances(provider);
            if (instanceTypes == null)
                return List.of();
            return instanceTypes.stream()
                .filter(instanceType -> instanceType != null && !instanceType.isBlank())
                .map(instanceType -> CloudInstanceId.of(BoaviztaModule.VOCABULARY, instanceType))
                .toList();
        }
        catch (FeignException e) {
            logger.warn("Could not list the instance types of provider {} from Boavizta: {}", provider, e.getMessage());
            return List.of();
        }
    }
}
