package tech.illuin.wombat.core.term.glossary;

/** What a model reads or writes: those of models.dev and OpenRouter. */
public enum Modality implements Choice
{
    TEXT("text", "Text"),
    IMAGE("image", "Images"),
    PDF("pdf", "PDF documents"),
    AUDIO("audio", "Audio"),
    VIDEO("video", "Video"),
    ;

    private final String key;
    private final String description;

    Modality(String key, String description)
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
