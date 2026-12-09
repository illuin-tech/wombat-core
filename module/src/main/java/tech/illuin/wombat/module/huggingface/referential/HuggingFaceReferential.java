package tech.illuin.wombat.module.huggingface.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.core.term.glossary.Architecture;
import tech.illuin.wombat.core.term.glossary.Choice;
import tech.illuin.wombat.core.term.glossary.Glossary.Models;
import tech.illuin.wombat.core.term.glossary.Quantization;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.huggingface.connector.HuggingFaceClient;
import tech.illuin.wombat.module.huggingface.connector.model.HuggingFaceModel;
import tech.illuin.wombat.module.huggingface.connector.model.HuggingFaceModel.BaseModels;
import tech.illuin.wombat.module.huggingface.connector.model.HuggingFaceModel.Config;
import tech.illuin.wombat.module.huggingface.connector.model.HuggingFaceModel.Weights;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static tech.illuin.wombat.core.term.MetadataValue.flag;
import static tech.illuin.wombat.core.term.MetadataValue.items;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.term;

/**
 * The language models some authors publish on the Hugging Face Hub, by repository id, e.g. {@code hf:Qwen/Qwen3-32B},
 * with their size, quantization and base model.
 * <p>
 * The Hub holds millions of models, so only those of the configured authors are listed. A repository declaring no task
 * is kept: most of {@code mistralai}'s declare none.
 */
public class HuggingFaceReferential implements Referential
{
    private final HuggingFaceClient client;
    private final List<String> authors;

    private static final Set<String> LANGUAGE_TASKS = Set.of("text-generation", "image-text-to-text");
    /* The names configs give a quantization besides the glossary's key: older ones, and vLLM's for the same weights */
    private static final Map<String, Quantization> QUANT_METHODS = Map.ofEntries(
        Map.entry("auto_round", Quantization.AUTO_ROUND),
        Map.entry("inc", Quantization.AUTO_ROUND),
        Map.entry("auto_awq", Quantization.AWQ),
        Map.entry("awq_marlin", Quantization.AWQ),
        Map.entry("auto_gptq", Quantization.GPTQ),
        Map.entry("gptq_marlin", Quantization.GPTQ),
        Map.entry("modelopt_fp4", Quantization.MODELOPT),
        Map.entry("modelopt_mixed", Quantization.MODELOPT),
        Map.entry("modelopt_mxfp8", Quantization.MODELOPT),
        Map.entry("modelopt_int8", Quantization.MODELOPT),
        Map.entry("gpt_oss_mxfp4", Quantization.MXFP4)
    );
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
        List<TermEntry> entries = new ArrayList<>();
        for (String author : this.authors)
            entries.addAll(this.models(author));
        return List.copyOf(entries);
    }

    private List<TermEntry> models(String author)
    {
        try {
            List<HuggingFaceModel> models = this.client.models(author);
            // shortcut: one page of the most downloaded (google, nvidia and allenai fill it), follow the Link header if their LLMs fall off it
            if (models.size() >= HuggingFaceClient.PAGE_SIZE)
                logger.debug("Hugging Face author {} has more than {} models, the least downloaded are not listed", author, HuggingFaceClient.PAGE_SIZE);
            return models.stream()
                .filter(model -> model.id() != null && (model.pipelineTag() == null || LANGUAGE_TASKS.contains(model.pipelineTag())))
                .sorted(Comparator.comparing(HuggingFaceModel::id))
                .map(HuggingFaceReferential::entry)
                .toList();
        }
        catch (FeignException e) {
            logger.warn("Could not list the models of author {} from Hugging Face: {}", author, e.getMessage());
            return List.of();
        }
    }

    private static TermEntry entry(HuggingFaceModel model)
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        /* a repository on the Hub publishes its weights, whatever its license */
        metadata.put(Models.OPEN_WEIGHTS.key(), flag(true));
        Weights weights = model.safetensors() != null ? model.safetensors() : model.gguf();
        if (weights != null && weights.total() != null)
            metadata.put(Models.PARAMETERS.key(), numeric(weights.total(), null));

        Config config = model.config();
        // the Hub drops the experts of a multimodal MoE's config (Llama 4, Qwen3-VL), so no model is said to be dense
        if (config != null && (config.numExperts() != null || config.numExpertsPerTok() != null))
            metadata.put(Models.ARCHITECTURE.key(), Architecture.MOE.text());
        String method = config == null || config.quantizationConfig() == null ? null : config.quantizationConfig().quantMethod();
        if (method != null)
            Optional.<Choice>ofNullable(QUANT_METHODS.get(method.toLowerCase()))
                .or(() -> Models.QUANTIZATION.choice(method))
                .ifPresent(quantization -> metadata.put(Models.QUANTIZATION.key(), quantization.text()));
        else if (model.gguf() != null)
            metadata.put(Models.QUANTIZATION.key(), Quantization.GGUF.text());

        BaseModels base = model.baseModels();
        List<MetadataValue> bases = base == null || base.models() == null ? List.of() : base.models().stream()
            .filter(ref -> ref.id() != null)
            .<MetadataValue>map(ref -> term(ModelId.of(HuggingFaceModule.VOCABULARY, ref.id())))
            .toList();
        if (!bases.isEmpty())
            metadata.put(Models.BASE_MODEL.key(), bases.size() == 1 ? bases.getFirst() : items(bases));
        if (!bases.isEmpty() && base.relation() != null)
            Models.BASE_MODEL_RELATION.choice(base.relation()).ifPresent(relation -> metadata.put(Models.BASE_MODEL_RELATION.key(), relation.text()));

        return new TermEntry(ModelId.of(HuggingFaceModule.VOCABULARY, model.id()), null, metadata);
    }
}
