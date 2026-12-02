package tech.illuin.wombat.module.ecologits.connector.model;

import java.util.List;

/**
 * The models Ecologits knows for a provider, with their architecture left out.
 */
public record EcologitsModelsResponse(
    List<Model> models
) {
    public record Model(
        String provider,
        String name
    ) {}
}
