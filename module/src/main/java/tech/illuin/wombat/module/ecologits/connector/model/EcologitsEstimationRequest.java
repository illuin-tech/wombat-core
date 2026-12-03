package tech.illuin.wombat.module.ecologits.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.KnownTerm;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.module.ecologits.EcologitsModule;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public record EcologitsEstimationRequest(
    @JsonProperty("provider") Provider provider,
    @JsonProperty("model_name") String modelName,
    @JsonProperty("output_token_count") long outputTokenCount,
    @JsonProperty("electricity_mix_zone") String electricityMixZone
) {
    public enum Provider implements KnownTerm
    {
        anthropic("Anthropic"),
        mistralai("Mistral AI"),
        openai("OpenAI"),
        huggingface_hub("Hugging Face Hub"),
        cohere("Cohere"),
        google_genai("Google Gen AI"),
        ;

        private final String label;

        private static final Map<String, Provider> index;

        static {
            index = new HashMap<>();
            for (Provider p : Provider.values())
                index.put(p.name(), p);
        }

        Provider(String label)
        {
            this.label = label;
        }

        @Override
        public ModelProviderId term()
        {
            return ModelProviderId.of(EcologitsModule.VOCABULARY, this.name());
        }

        @Override
        public TermEntry entry()
        {
            return new TermEntry(this.term(), this.label, Map.of());
        }

        public static Optional<Provider> forKey(String key)
        {
            return Optional.ofNullable(index.get(key));
        }
    }
}
