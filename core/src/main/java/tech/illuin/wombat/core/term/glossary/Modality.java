package tech.illuin.wombat.core.term.glossary;

import java.util.List;

/** What a model reads or writes: those of models.dev and OpenRouter. */
public enum Modality implements Choice
{
    TEXT("text", "Text"),
    IMAGE("image", "Images"),
    PDF("pdf", "PDF documents", "file"),
    AUDIO("audio", "Audio"),
    VIDEO("video", "Video"),
    ;

    private final String key;
    private final String description;
    private final List<String> aliases;

    Modality(String key, String description, String... aliases)
    {
        this.key = key;
        this.description = description;
        this.aliases = List.of(aliases);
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
    public List<String> aliases()
    {
        return aliases;
    }
}
