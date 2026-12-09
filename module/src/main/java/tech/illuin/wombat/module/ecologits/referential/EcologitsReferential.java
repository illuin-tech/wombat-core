package tech.illuin.wombat.module.ecologits.referential;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.core.term.glossary.Glossary.Models;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.huggingface.HuggingFaceModule;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClient;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationRequest.Provider;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse.Metric.EcologitsRange;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse.Architecture;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse.Model;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse.Parameters;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsModelsResponse.Warning;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static tech.illuin.wombat.core.term.MetadataValue.items;
import static tech.illuin.wombat.core.term.MetadataValue.numeric;
import static tech.illuin.wombat.core.term.MetadataValue.numericRange;
import static tech.illuin.wombat.core.term.MetadataValue.term;

/**
 * The providers Ecologits takes, and the models it lists for each of them, with their architecture and warnings.
 */
public class EcologitsReferential implements Referential
{
    private final EcologitsClient client;

    /** The key of a model's provider in Ecologits, the one whose list holds it: Ecologits estimates the model under it. */
    public static final String PROVIDER_KEY = "provider";

    private static final Logger logger = LoggerFactory.getLogger(EcologitsReferential.class);

    public EcologitsReferential(EcologitsClient client)
    {
        this.client = client;
    }

    @Override
    public Vocabulary vocabulary()
    {
        return EcologitsModule.VOCABULARY;
    }

    /**
     * @return every provider, each followed by its models; a provider whose models cannot be listed is left without
     */
    @Override
    public List<TermEntry> entries()
    {
        Map<Term, TermEntry> entries = new LinkedHashMap<>();
        for (Provider provider : Provider.values())
        {
            TermEntry entry = provider.entry();
            entries.putIfAbsent(entry.term(), entry);
            this.models(provider).forEach(model -> entries.putIfAbsent(model.term(), model));
        }
        return List.copyOf(entries.values());
    }

    private List<TermEntry> models(Provider provider)
    {
        try {
            EcologitsModelsResponse response = this.client.models(provider.name());
            if (response == null || response.models() == null)
                return List.of();
            return response.models().stream()
                .filter(model -> model.name() != null && !model.name().isBlank())
                .map(model -> entry(provider, model))
                .toList();
        }
        catch (FeignException e) {
            logger.warn("Could not list the models of provider {} from Ecologits: {}", provider, e.getMessage());
            return List.of();
        }
    }

    private static TermEntry entry(Provider provider, Model model)
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        /* Ecologits estimates a model under the provider that lists it, whoever serves it */
        metadata.put(PROVIDER_KEY, term(provider.term()));
        /* its Hugging Face models are keyed by their repository */
        if (provider == Provider.huggingface_hub)
            metadata.put(Models.HUGGINGFACE_ID.key(), term(ModelId.of(HuggingFaceModule.VOCABULARY, model.name())));
        Architecture architecture = model.architecture();
        if (architecture != null)
        {
            if (architecture.type() != null)
                Models.ARCHITECTURE.choice(architecture.type()).ifPresent(type -> metadata.put(Models.ARCHITECTURE.key(), type.text()));
            Parameters parameters = architecture.parameters();
            if (parameters != null && parameters.total() != null)
                metadata.put(Models.PARAMETERS.key(), count(parameters.total()));
            if (parameters != null && parameters.active() != null)
                metadata.put(Models.ACTIVE_PARAMETERS.key(), count(parameters.active()));
        }
        if (model.warnings() != null)
        {
            List<MetadataValue> warnings = model.warnings().stream()
                .map(Warning::message)
                .filter(Objects::nonNull)
                .<MetadataValue>map(MetadataValue::text)
                .toList();
            if (!warnings.isEmpty())
                metadata.put("warnings", items(warnings));
        }
        return new TermEntry(ModelId.of(EcologitsModule.VOCABULARY, model.name()), null, metadata);
    }

    /**
     * @return a count of parameters, which Ecologits gives in billions, as a number or a range
     */
    private static MetadataValue count(EcologitsRange billions)
    {
        if (billions.min() == billions.max())
            return numeric(BigDecimal.valueOf(billions.min()).movePointRight(9), null);
        return numericRange(BigDecimal.valueOf(billions.min()).movePointRight(9), BigDecimal.valueOf(billions.max()).movePointRight(9), null);
    }
}
