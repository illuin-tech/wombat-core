package tech.illuin.wombat.module.openmodels.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.openmodels.OpenModelsModule;
import tech.illuin.wombat.module.openmodels.connector.OpenModelsClient;
import tech.illuin.wombat.module.openmodels.connector.model.OpenModelsPage;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * The inference providers and the models the OpenModels registry lists.
 * <p>
 * An OpenModels provider is whoever serves a model through an API (Together AI, Amazon Bedrock…), its own developer
 * included (Anthropic, OpenAI…).
 */
public class OpenModelsReferential implements Referential
{
    private final OpenModelsClient client;

    private static final Logger logger = LoggerFactory.getLogger(OpenModelsReferential.class);

    public OpenModelsReferential(OpenModelsClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return OpenModelsModule.VOCABULARY;
    }

    /**
     * @return every provider, then every model; a listing failing midway keeps the pages read before
     */
    @Override
    public List<Term> terms()
    {
        List<Term> terms = new ArrayList<>();
        this.list("providers", this.client::providers, key -> ModelProviderId.of(OpenModelsModule.VOCABULARY, key), terms);
        this.list("models", this.client::models, key -> ModelId.of(OpenModelsModule.VOCABULARY, key), terms);
        return List.copyOf(terms);
    }

    private void list(String what, IntFunction<OpenModelsPage> fetch, Function<String, Term> term, List<Term> terms)
    {
        try {
            for (int page = 1; ; page++)
            {
                OpenModelsPage response = fetch.apply(page);
                if (response == null || response.items() == null)
                    return;
                response.items().stream()
                    .map(OpenModelsPage.Entry::id)
                    .filter(id -> id != null && !id.isBlank())
                    .map(term)
                    .forEach(terms::add);
                if (response.pagination() == null || page >= response.pagination().totalPages())
                    return;
            }
        }
        catch (FeignException e) {
            logger.warn("Could not list the {} of OpenModels: {}", what, e.getMessage());
        }
    }
}
