package tech.illuin.wombat.core.term.glossary;

/** How a model's parameters are used per token. */
public enum Architecture implements Choice
{
    DENSE("dense", "All of them"),
    MOE("moe", "A mixture of experts: those of the experts routed to"),
    ;

    private final String key;
    private final String description;

    Architecture(String key, String description)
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
