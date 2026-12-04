package tech.illuin.wombat.module.openmodels.connector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * A page of models or providers, with only their ids kept.
 */
public record OpenModelsPage(
    List<Entry> items,
    Pagination pagination
) {
    public record Entry(
        String id
    ) {}

    public record Pagination(
        @JsonProperty("total_pages") int totalPages
    ) {}
}
