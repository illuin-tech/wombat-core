package tech.illuin.wombat.core.term.glossary;

import java.util.List;
import java.util.Optional;

public final class Glossary
{
    private Glossary() {}

    /**
     * What a model referential may say of an entry, whatever its vocabulary. An entry is a model, a variant of one, or a
     * model as one provider serves it: its figures, prices included, are that entry's. A key the vocabulary does not
     * know is left out, never guessed or written as zero. A key with {@link Chapter#choices() choices} takes the key of
     * one of them as text, or a list of them; a source's value outside them is left out, never written as is.
     */
    public enum Models implements Chapter
    {
        PRODUCER_ID("producer-id", "The lab that made the model, the term of a model provider, e.g. modelsdev:anthropic"),
        PRODUCER_MODEL_ID("producer-model-id", "The model's id at the lab that made it, e.g. claude-sonnet-4-5"),
        FAMILY("model-family", "The line of models it belongs to, by the id its lab gives it, e.g. claude-opus"),
        BASE_MODEL("base-model", "The model this entry is a form of, a term: a variant's model, a served model's model, or what a quantization, finetune or adapter derives from; a list of terms for a merge"),
        BASE_MODEL_RELATION("base-model-relation", "How it derives from its base model", BaseModelRelation.values()),
        HUGGINGFACE_ID("huggingface-id", "The Hugging Face repository of its weights, an hf term, e.g. hf:Qwen/Qwen3-32B"),
        RELEASE_DATE("release-date", "The first day of its release"),
        OPEN_WEIGHTS("open-weights", "Whether its weights are published"),
        PARAMETERS("parameters", "Its total parameters, a count"),
        ACTIVE_PARAMETERS("active-parameters", "For a mixture of experts, the parameters active per token, a count"),
        ARCHITECTURE("architecture", "How its parameters are used per token", Architecture.values()),
        QUANTIZATION("quantization", "How its weights are quantized; left out for full-precision weights", Quantization.values()),
        CONTEXT_LENGTH("context-length", "Its context window, input and output together, a count of tokens"),
        OUTPUT_LENGTH("output-length", "The most tokens one response may hold, a count"),
        INPUT_MODALITIES("input-modalities", "What it reads, a list", Modality.values()),
        OUTPUT_MODALITIES("output-modalities", "What it writes, a list", Modality.values()),
        REASONING("reasoning", "Whether it reasons before answering, spending output tokens on it"),
        INPUT_PRICE("input-price", "The list price of a million uncached input tokens, at the base rate, in the currency its source quotes"),
        CACHED_INPUT_PRICE("cached-input-price", "The list price of a million input tokens read from the prompt cache, in the currency its source quotes; input-price applies when left out"),
        CACHE_WRITE_PRICE("cache-write-price", "The list price of a million input tokens written to the prompt cache, in the currency its source quotes"),
        OUTPUT_PRICE("output-price", "The list price of a million output tokens, reasoning tokens included, in the currency its source quotes"),
        ;

        private final String key;
        private final String description;
        private final List<Choice> choices;

        Models(String key, String description, Choice... choices)
        {
            this.key = key;
            this.description = description;
            this.choices = List.of(choices);
        }

        @Override
        public String key()
        {
            return key;
        }

        @Override
        public String description()
        {
            return description;
        }

        @Override
        public List<Choice> choices()
        {
            return choices;
        }
    }

    public interface Chapter
    {
        String key();

        String description();

        /** The values the key takes, empty when it isn't one of a known set. */
        List<Choice> choices();

        /** The choice of this key, whatever the case, empty when there is none: the value is then left out. */
        default Optional<Choice> choice(String key)
        {
            return choices().stream().filter(choice -> choice.key().equalsIgnoreCase(key)).findFirst();
        }
    }
}
