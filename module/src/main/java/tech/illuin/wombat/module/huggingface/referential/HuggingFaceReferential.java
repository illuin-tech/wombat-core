package tech.illuin.wombat.module.huggingface.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.huggingface.connector.HuggingFaceClient;
import tech.illuin.wombat.module.huggingface.connector.model.HuggingFaceModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The language models some authors publish on the Hugging Face Hub, by repository id, e.g. {@code hf:Qwen/Qwen3-32B}.
 * <p>
 * The Hub holds millions of models, so only those of the configured authors are listed. A repository declaring no task
 * is kept: most of {@code mistralai}'s declare none.
 */
public class HuggingFaceReferential implements Referential
{
    private final HuggingFaceClient client;
    private final List<String> authors;

    private static final Set<String> LANGUAGE_TASKS = Set.of("text-generation", "image-text-to-text");
    private static final Logger logger = LoggerFactory.getLogger(HuggingFaceReferential.class);

    public HuggingFaceReferential(HuggingFaceClient client, List<String> authors)
    {
        this.client = client;
        this.authors = List.copyOf(authors);
    }

    @Override
    public Vocabulary vocabulary()
    {
        return HuggingFaceModule.VOCABULARY;
    }

    /**
     * @return the language models of every author, in the authors' order, each author's sorted; an author whose models
     *         cannot be listed is left out
     */
    @Override
    public List<TermEntry> entries()
    {
        List<Term> terms = new ArrayList<>();
        for (String author : this.authors)
            this.models(author).forEach(terms::add);
        return terms.stream().map(TermEntry::of).toList();
    }

    private List<ModelId> models(String author)
    {
        try {
            List<HuggingFaceModel> models = this.client.models(author);
            // shortcut: one page of the most downloaded (google, nvidia and allenai fill it), follow the Link header if their LLMs fall off it
            if (models.size() >= HuggingFaceClient.PAGE_SIZE)
                logger.debug("Hugging Face author {} has more than {} models, the least downloaded are not listed", author, HuggingFaceClient.PAGE_SIZE);
            return models.stream()
                .filter(model -> model.id() != null && (model.pipelineTag() == null || LANGUAGE_TASKS.contains(model.pipelineTag())))
                .map(HuggingFaceModel::id)
                .sorted()
                .map(id -> ModelId.of(HuggingFaceModule.VOCABULARY, id))
                .toList();
        }
        catch (FeignException e) {
            logger.warn("Could not list the models of author {} from Hugging Face: {}", author, e.getMessage());
            return List.of();
        }
    }
}
