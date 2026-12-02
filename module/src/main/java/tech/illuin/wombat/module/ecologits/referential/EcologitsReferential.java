package tech.illuin.wombat.module.ecologits.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClient;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationRequest.Provider;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The providers Ecologits takes, and the models it lists for each of them.
 */
public class EcologitsReferential implements Referential
{
    private final EcologitsClient client;

    private static final Logger logger = LoggerFactory.getLogger(EcologitsReferential.class);

    public EcologitsReferential(EcologitsClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return EcologitsModule.VOCABULARY;
    }

    /**
     * @return every provider, each followed by its models; a provider whose models cannot be listed is left without
     */
    @Override
    public List<Term> terms()
    {
        Set<Term> terms = new LinkedHashSet<>();
        for (Provider provider : Provider.values())
        {
            terms.add(provider.term());
            this.models(provider).forEach(terms::add);
        }
        return List.copyOf(terms);
    }

    private List<ModelId> models(Provider provider)
    {
        try {
            EcologitsModelsResponse response = this.client.models(provider.name());
            if (response == null || response.models() == null)
                return List.of();
            return response.models().stream()
                .map(EcologitsModelsResponse.Model::name)
                .filter(name -> name != null && !name.isBlank())
                .map(name -> ModelId.of(EcologitsModule.VOCABULARY, name))
                .toList();
        }
        catch (FeignException e) {
            logger.warn("Could not list the models of provider {} from Ecologits: {}", provider, e.getMessage());
            return List.of();
        }
    }
}
