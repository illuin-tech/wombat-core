package tech.illuin.wombat.core.term.glossary;

/** How a model derives from its base model. */
public enum BaseModelRelation implements Choice
{
    QUANTIZED("quantized", "Its weights, quantized"),
    FINETUNE("finetune", "Its weights, trained further"),
    ADAPTER("adapter", "An adapter, e.g. a LoRA, loaded over its weights"),
    MERGE("merge", "A merge of its weights with others'"),
    ;

    private final String key;
    private final String description;

    BaseModelRelation(String key, String description)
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
}
