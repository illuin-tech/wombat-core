package tech.illuin.wombat.core.asset.profile;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProfileOriginTest
{
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void serialize_describesTheOrigin()
    {
        JsonNode json = this.objectMapper.valueToTree(ProfileOrigin.DECLARED);

        assertEquals("DECLARED", json.path("name").asString());
        assertEquals("Declared", json.path("label").asString());
        assertEquals("The profile is the one declared on the asset", json.path("description").asString());
    }

    @Test
    void serialize_describesTheGenericInferredOrigin()
    {
        JsonNode json = this.objectMapper.valueToTree(ProfileOrigin.INFERRED);

        assertEquals("INFERRED", json.path("name").asString());
        assertEquals("Inferred", json.path("label").asString());
    }

    /* How a host reads back an origin whatever module defined it */
    @Test
    void deserialize_readsAnOriginBackAsRecorded() throws JacksonException
    {
        String json = this.objectMapper.writeValueAsString(TestOrigin.FROM_TEST);

        RecordedOrigin origin = this.objectMapper.readValue(json, RecordedOrigin.class);

        assertEquals(new RecordedOrigin("FROM_TEST", "From the test", "The profile comes from the test"), origin);
    }

    /* An enum of a module, which Jackson would otherwise write as its name */
    @Test
    void serialize_describesAModuleOrigin_asAPropertyToo() throws JacksonException
    {
        String json = this.objectMapper.writeValueAsString(Map.of("origin", TestOrigin.FROM_TEST));

        assertEquals("{\"origin\":{\"name\":\"FROM_TEST\",\"label\":\"From the test\",\"description\":\"The profile comes from the test\"}}", json);
    }

    private enum TestOrigin implements ProfileOrigin
    {
        FROM_TEST;

        @Override
        public String label()
        {
            return "From the test";
        }

        @Override
        public String description()
        {
            return "The profile comes from the test";
        }
    }
}
