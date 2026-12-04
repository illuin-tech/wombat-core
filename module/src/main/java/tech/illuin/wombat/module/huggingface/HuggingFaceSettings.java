package tech.illuin.wombat.module.huggingface;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.module.ModuleSettings;

import java.util.List;
import java.util.Objects;

@JsonClassDescription("The Hugging Face Hub the Hugging Face module reads, and whose models it lists")
public record HuggingFaceSettings(
    @NotBlank @JsonPropertyDescription("Base URI of the Hugging Face Hub") String uri,
    @JsonPropertyDescription("HTTP proxy URL, with a host and a port") String proxyUrl,
    @JsonPropertyDescription("Users or organizations whose models are listed, the main open-weight labs by default") List<String> authors
) implements ModuleSettings
{
    public static final String DEFAULT_URI = "https://huggingface.co/";
    /** The labs whose open-weight models are the most served, and those EcoLogits estimates. */
    public static final List<String> DEFAULT_AUTHORS = List.of(
        "meta-llama", "mistralai", "mistral-community", "Qwen", "google", "deepseek-ai", "microsoft", "nvidia", "openai",
        "ibm-granite", "allenai", "HuggingFaceTB", "CohereLabs", "moonshotai", "zai-org", "MiniMaxAI", "tiiuae", "OpenLLM-France"
    );
    /** The public Hub, reached directly: what applies when the host gives the module no settings. */
    public static final HuggingFaceSettings DEFAULT = new HuggingFaceSettings(DEFAULT_URI, null, null);

    public HuggingFaceSettings
    {
        Objects.requireNonNull(uri, "uri cannot be null");
        authors = authors == null ? DEFAULT_AUTHORS : List.copyOf(authors);
    }

    @Override
    public ModuleType type()
    {
        return HuggingFaceModule.TYPE;
    }
}
