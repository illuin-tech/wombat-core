package tech.illuin.wombat.core.asset.profile;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

        assertEquals("DECLARED", json.path("name").asText());
        assertEquals("Declared", json.path("label").asText());
        assertEquals("The server profile is the one declared on the asset", json.path("description").asText());
    }

    /* An enum of a module, which Jackson would otherwise write as its name */
    @Test
    void serialize_describesAModuleOrigin_asAPropertyToo() throws JsonProcessingException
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
