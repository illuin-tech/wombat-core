package tech.illuin.wombat.module.models_dev.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.models_dev.ModelsDevModule;
import tech.illuin.wombat.module.models_dev.connector.ModelsDevClient;
import tech.illuin.wombat.module.models_dev.connector.model.ModelsDevProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The labs of the models.dev catalog, and their models by canonical id, e.g. {@code modelsdev:anthropic} and
 * {@code modelsdev:anthropic/claude-opus-4-5}.
 * <p>
 * The catalog lists its models per provider, under each provider's own id. Only the canonical ids name a model whoever
 * serves it, so they alone are listed: the providers' own ids are what translations link them to.
 */
public class ModelsDevReferential implements Referential
{
    private final ModelsDevClient client;

    private static final Logger logger = LoggerFactory.getLogger(ModelsDevReferential.class);

    public ModelsDevReferential(ModelsDevClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return ModelsDevModule.VOCABULARY;
    }

    /**
     * @return every lab, each followed by its models, sorted; none when the catalog cannot be fetched
     */
    @Override
    public List<TermEntry> entries()
    {
        Map<String, ModelsDevProvider> catalog;
        try {
            catalog = this.client.catalog();
        }
        catch (FeignException e) {
            logger.warn("Could not fetch the models.dev catalog: {}", e.getMessage());
            return List.of();
        }

        SortedMap<String, SortedSet<String>> modelsByLab = new TreeMap<>();
        for (ModelsDevProvider provider : catalog.values())
        {
            for (ModelsDevProvider.Model model : provider.models().values())
            {
                String canonical = model.canonicalModelId();
                int slash = canonical == null ? -1 : canonical.indexOf('/');
                if (slash > 0 && slash < canonical.length() - 1)
                    modelsByLab.computeIfAbsent(canonical.substring(0, slash), lab -> new TreeSet<>()).add(canonical);
            }
        }

        List<Term> terms = new ArrayList<>();
        modelsByLab.forEach((lab, models) -> {
            terms.add(ModelProviderId.of(ModelsDevModule.VOCABULARY, lab));
            models.forEach(model -> terms.add(ModelId.of(ModelsDevModule.VOCABULARY, model)));
        });
        return terms.stream().map(TermEntry::of).toList();
    }
}
