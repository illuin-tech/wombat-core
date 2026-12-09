package tech.illuin.wombat.module;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import tech.illuin.wombat.core.asset.Asset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks an asset's configuration follows the convention a host relies on to store it apart: its JSON properties are
 * named after the asset fields it is derived from, with their values.
 */
public final class ConfigurationConvention
{
    private static final JsonMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

    private ConfigurationConvention() {}

    public static void assertNamedAfterItsFields(Asset asset)
    {
        JsonNode definition = MAPPER.valueToTree(asset);
        JsonNode configuration = MAPPER.valueToTree(asset.configuration());
        assertTrue(configuration.isObject() && !configuration.isEmpty(), "Asset " + asset.identity().id() + " has no configuration to check");
        configuration.fieldNames().forEachRemaining(field ->
            assertEquals(definition.get(field), configuration.get(field), "Configuration field " + field + " is not the asset's own")
        );
    }
}
