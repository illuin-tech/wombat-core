package tech.illuin.wombat.module.boavizta.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClient;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaServerProvider;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The cloud providers Boavizta takes, and the instance types it lists for each of them.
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
    public List<Term> terms()
    {
        Set<Term> terms = new LinkedHashSet<>();
        for (BoaviztaServerProvider provider : BoaviztaServerProvider.values())
        {
            terms.add(provider.term());
            this.instanceTypes(provider).forEach(terms::add);
        }
        return List.copyOf(terms);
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
