package tech.illuin.wombat.module.openmodels.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * A page of models or providers, with what the referential gives of them; a provider has an id and a name only.
 */
public record OpenModelsPage(
    List<Entry> items,
    Pagination pagination
) {
    /**
     * @param parameterCount       served as a string of digits, e.g. {@code "2740000000000"}
     * @param activeParameterCount served as a string of digits
     */
    public record Entry(
        String id,
        String name,
        @JsonProperty("context_window") Long contextWindow,
        @JsonProperty("parameter_count") Long parameterCount,
        @JsonProperty("active_parameter_count") Long activeParameterCount
    ) {}

    public record Pagination(
        @JsonProperty("total_pages") int totalPages
    ) {}
}
