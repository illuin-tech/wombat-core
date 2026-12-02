package tech.illuin.wombat.module.ecologits.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.KnownTerm;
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
        anthropic, mistralai, openai, huggingface_hub, cohere, google_genai;

        private static final Map<String, Provider> index;

        static {
            index = new HashMap<>();
            for (Provider p : Provider.values())
                index.put(p.name(), p);
        }

        @Override
        public ModelProviderId term()
        {
            return ModelProviderId.of(EcologitsModule.VOCABULARY, this.name());
        }

        public static Optional<Provider> forKey(String key)
        {
            return Optional.ofNullable(index.get(key));
        }
    }
}
