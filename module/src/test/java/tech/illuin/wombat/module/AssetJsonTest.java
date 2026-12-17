package tech.illuin.wombat.module;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@code type} property of an asset names the module whose classes read its profile and settings, and is its
 * identity's {@link AssetIdentity#assetType()}.
 */
class AssetJsonTest
{
    private static final ObjectMapper MAPPER = JsonMapper.builderWithJackson2Defaults().addModule(AssetJson.all()).build();
    private static final String TYPE = LLMStaticModule.TYPE.name();
    private static final Asset ASSET = Asset.of(AssetIdentity.of("llm", "env", LLMStaticModule.TYPE), LLMStaticModule.TYPE, new LLMStaticProfile(List.of(new LLMStaticProfile.ModelConfig(
            ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), Country.FRANCE, 1000L, 500, List.of(new ConstantScenario())
        ))), Settings.NONE);
    private static final String PROFILE = """
        {
          "models": [{
            "provider": "mistralai",
            "model": "mistral-large-latest",
            "location": "FRA",
            "requestPerYear": 1000,
            "outputTokenPerRequest": 500,
            "scenarios": [{"type": "constant"}]
          }]
        }""";

    @Test
    void read_takesTheProfileClassAndTheIdentityTypeFromTheTypeProperty()
    {
        Asset asset = MAPPER.readValue("""
            {"type": "%s", "id": "llm", "environment-id": "env", "profile": %s}
            """.formatted(TYPE, PROFILE), Asset.class);

        assertEquals(AssetIdentity.of("llm", "env", TYPE), asset.identity());
        assertEquals(LLMStaticModule.TYPE, asset.type());
        assertInstanceOf(LLMStaticProfile.class, asset.profile());
        assertEquals(Settings.NONE, asset.settings());
    }

    @Test
    void write_emitsTheTypePropertyOnce()
    {
        String json = MAPPER.writeValueAsString(ASSET);
        JsonNode node = MAPPER.readTree(json);

        assertEquals(TYPE, node.get("type").asString());
        assertFalse(node.has("settings"));
        assertEquals(1, json.split("\"type\":\"" + TYPE + "\"", -1).length - 1);
        assertEquals(ASSET, MAPPER.readValue(json, Asset.class));
    }

    /* A setting left at the root would otherwise be dropped silently, the app's mappers ignoring unknown properties */
    @Test
    void read_rejectsAPropertyOutsideTheSettings()
    {
        MismatchedInputException e = assertThrows(MismatchedInputException.class, () -> MAPPER.readValue("""
            {"type": "%s", "id": "llm", "environment-id": "env", "namespaces": ["app"], "profile": %s}
            """.formatted(TYPE, PROFILE), Asset.class));

        assertTrue(e.getMessage().contains("'namespaces'"), e.getMessage());
    }

    @Test
    void read_rejectsAnAssetWithoutProfile()
    {
        assertThrows(MismatchedInputException.class, () -> MAPPER.readValue("""
            {"type": "%s", "id": "llm", "environment-id": "env"}
            """.formatted(TYPE), Asset.class));
    }

    @Test
    void read_rejectsSettingsForAnAssetTypeTakingNone()
    {
        assertThrows(MismatchedInputException.class, () -> MAPPER.readValue("""
            {"type": "%s", "id": "llm", "environment-id": "env", "profile": %s, "settings": {}}
            """.formatted(TYPE, PROFILE), Asset.class));
    }

    @Test
    void identity_writesItsTypeOnItsOwn()
    {
        ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
        AssetIdentity identity = ASSET.identity();

        assertEquals(TYPE, mapper.readTree(mapper.writeValueAsString(identity)).get("type").asString());
        assertEquals(identity, mapper.readValue(mapper.writeValueAsString(identity), AssetIdentity.class));
    }
}
