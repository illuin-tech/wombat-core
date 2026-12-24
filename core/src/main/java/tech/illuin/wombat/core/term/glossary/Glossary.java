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
        PROVIDER_ID("provider-id", "The organization whose API serves the model and bills for it, e.g. Together AI, Amazon Bedrock, or the lab itself"),
        PROVIDER_MODEL_ID("provider-model-id", "The id the provider's API takes for the model, e.g. claude-sonnet-4-5-20250929"),
        FAMILY("model-family", "The line of models it belongs to, e.g. claude-opus"),
        BASE_MODEL("base-model", "The model this one is a form of: a variant's model, a served model's model, or the model a quantization, finetune, adapter or merge derives from"),
        BASE_MODEL_RELATION("base-model-relation", "How it derives from its base model", BaseModelRelation.values()),
        HUGGINGFACE_ID("huggingface-id", "The Hugging Face repository of its weights, e.g. Qwen/Qwen3-32B; the hf vocabulary lists only some authors' repositories, so it may not know this one"),
        RELEASE_DATE("release-date", "The first day of its release"),
        OPEN_WEIGHTS("open-weights", "Whether its weights are published"),
        PARAMETERS("parameters", "Its total number of parameters"),
        ACTIVE_PARAMETERS("active-parameters", "For a mixture of experts, the number of parameters active per token"),
        ARCHITECTURE("architecture", "How its parameters are used per token", Architecture.values()),
        QUANTIZATION("quantization", "How its weights are quantized", Quantization.values()),
        CONTEXT_LENGTH("context-length", "Its context window in tokens, input and output together"),
        OUTPUT_LENGTH("output-length", "The most tokens one response may hold"),
        INPUT_MODALITIES("input-modalities", "What it reads", Modality.values()),
        OUTPUT_MODALITIES("output-modalities", "What it writes", Modality.values()),
        REASONING("reasoning", "Whether it reasons before answering, spending output tokens on it"),
        INPUT_PRICE("input-price", "The list price of a million uncached input tokens, at the base rate"),
        CACHED_INPUT_PRICE("cached-input-price", "The list price of a million input tokens read from the prompt cache; input-price applies when there is none"),
        CACHE_WRITE_PRICE("cache-write-price", "The list price of a million input tokens written to the prompt cache"),
        OUTPUT_PRICE("output-price", "The list price of a million output tokens, reasoning tokens included"),
        MOVING("moving", "Whether its id is an alias that points at another model over time, e.g. the latest of a line"),
        ROUTER("router", "Whether its id names a router that picks a model per request rather than a model"),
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

    /**
     * What a cloud referential may say of an instance type, whatever its vocabulary. A key the vocabulary does not know
     * is left out, never guessed or written as zero.
     */
    public enum CloudInstances implements Chapter
    {
        PROVIDER_ID("provider-id", "The cloud provider offering it, e.g. AWS"),
        VCPUS("vcpus", "Its number of virtual CPUs"),
        MEMORY("memory", "Its memory, in GB or GiB as its provider counts it"),
        GPUS("gpus", "Its number of GPUs, below one when it has a share of one"),
        ;

        private final String key;
        private final String description;

        CloudInstances(String key, String description)
        {
            this.key = key;
            this.description = description;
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
            return List.of();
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
