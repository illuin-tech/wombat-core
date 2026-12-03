package tech.illuin.wombat.module.llm_openrouter.catalog;

import tech.illuin.wombat.module.llm_openrouter.connector.model.ModelsResponse;
import tech.illuin.wombat.module.llm_openrouter.connector.model.ModelsResponse.Model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * OpenRouter's models by the key analytics give their traffic under: a model's permaslug, the identity analytics use,
 * followed by its variant for a variant, e.g. {@code openai/gpt-6.2-astra-20261117:batch} for
 * {@code openai/gpt-6.2-astra:batch}. A model listed only as a variant, e.g. {@code :free}, has no key without it.
 */
public final class OpenRouterCatalog
{
    private final Map<String, Model> models;

    public static final OpenRouterCatalog EMPTY = new OpenRouterCatalog(Map.of());

    private OpenRouterCatalog(Map<String, Model> models)
    {
        this.models = models;
    }

    public static OpenRouterCatalog of(ModelsResponse response)
    {
        if (response == null || response.data() == null)
            return EMPTY;
        Map<String, Model> models = new LinkedHashMap<>();
        for (Model model : response.data())
        {
            if (model.id() == null || model.id().isBlank())
                continue;
            models.putIfAbsent(key(model), model);
        }
        return new OpenRouterCatalog(Collections.unmodifiableMap(models));
    }

    /**
     * @return the model of {@code key}, empty when the catalog does not list it
     */
    public Optional<Model> model(String key)
    {
        return Optional.ofNullable(this.models.get(key));
    }

    /**
     * @return every model, by key, in the order the catalog lists them
     */
    public Map<String, Model> models()
    {
        return this.models;
    }

    /**
     * @return the author of a model, by its key, e.g. {@code anthropic} for {@code anthropic/claude-4.5-sonnet-20250929},
     *         and {@code google} for the moving alias {@code ~google/gemini-carbon-latest}
     */
    public static String author(String key)
    {
        String permaslug = permaslug(key);
        String slug = permaslug.startsWith("~") ? permaslug.substring(1) : permaslug;
        int slash = slug.indexOf('/');
        return slash > 0 ? slug.substring(0, slash) : slug;
    }

    /**
     * @param variant as analytics report it, none for the model itself when null or blank
     * @return the key of the traffic analytics report for {@code permaslug} in {@code variant}
     */
    public static String key(String permaslug, String variant)
    {
        return variant == null || variant.isBlank() ? permaslug : permaslug + ":" + variant;
    }

    /**
     * @return the permaslug of a key, without its variant
     */
    public static String permaslug(String key)
    {
        int colon = key.indexOf(':');
        return colon < 0 ? key : key.substring(0, colon);
    }

    /**
     * @return the variant of a key, empty for a model itself
     */
    public static Optional<String> variant(String key)
    {
        int colon = key.indexOf(':');
        return colon < 0 ? Optional.empty() : Optional.of(key.substring(colon + 1));
    }

    /* The variant follows the id's ":"; a model with no permaslug is keyed by its id */
    private static String key(Model model)
    {
        if (model.canonicalSlug() == null || model.canonicalSlug().isBlank())
            return model.id();
        return key(model.canonicalSlug(), variant(model.id()).orElse(null));
    }
}
