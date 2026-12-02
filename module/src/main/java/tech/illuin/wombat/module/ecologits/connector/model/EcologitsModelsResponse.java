package tech.illuin.wombat.module.ecologits.connector.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse.Metric.EcologitsRange;

import java.util.List;

/**
 * The models Ecologits knows for a provider.
 */
public record EcologitsModelsResponse(
    List<Model> models
) {
    public record Model(
        String provider,
        String name,
        Architecture architecture,
        List<Warning> warnings
    ) {}

    /**
     * @param type {@code dense} or {@code moe}
     */
    public record Architecture(
        String type,
        Parameters parameters
    ) {}

    /**
     * In billions, each a number or a range.
     *
     * @param total  the parameters of the model
     * @param active for a mixture of experts, the parameters active per token; null for a dense model
     */
    public record Parameters(
        EcologitsRange total,
        EcologitsRange active
    ) {
        /* A mixture of experts gives {total, active}, a dense model a {min, max} range */
        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public static Parameters of(
            @JsonProperty("total") EcologitsRange total,
            @JsonProperty("active") EcologitsRange active,
            @JsonProperty("min") Double min,
            @JsonProperty("max") Double max
        ) {
            if (total != null)
                return new Parameters(total, active);
            if (min != null && max != null)
                return new Parameters(new EcologitsRange(min, max), null);
            return new Parameters(null, null);
        }

        /* A dense model gives a number */
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static Parameters of(double total)
        {
            return new Parameters(EcologitsRange.of(total), null);
        }
    }

    public record Warning(
        String code,
        String message
    ) {}
}
