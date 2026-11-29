package tech.illuin.wombat.core.activity.commons;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.commons.PowerComponent.CPU;
import static tech.illuin.wombat.core.activity.commons.PowerComponent.GPU;
import static tech.illuin.wombat.core.activity.commons.PowerComponent.MEMORY;
import static tech.illuin.wombat.core.activity.commons.PowerComponent.PLATFORM;
import static tech.illuin.wombat.core.activity.commons.PowerState.ACTIVE_ONLY;
import static tech.illuin.wombat.core.activity.commons.PowerState.ALL;
import static tech.illuin.wombat.core.activity.commons.PowerState.IDLE_ONLY;

class PowerDrawTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void totalWatts_sumsTheParts()
    {
        PowerDraw draw = PowerDraw.of(
            PowerDraw.Part.of(CPU, ACTIVE_ONLY, 10.0),
            PowerDraw.Part.of(CPU, IDLE_ONLY, 14.0),
            PowerDraw.Part.of(MEMORY, ACTIVE_ONLY, 2.0)
        );

        assertEquals(26.0, draw.totalWatts());
        assertEquals(Set.of(CPU, MEMORY), draw.coverage());
        assertTrue(PowerDraw.NONE.isEmpty());
        assertEquals(0.0, PowerDraw.NONE.totalWatts());
    }

    /* Machines whose readings cover different hardware, e.g. an Intel node with a dram zone and an AMD node without */
    @Test
    void plus_keepsReadingsOfDifferentKindsApart()
    {
        PowerDraw intel = PowerDraw.of(new PowerDraw.Part(Set.of(CPU, MEMORY), ALL, 3));
        PowerDraw amd = PowerDraw.of(PowerDraw.Part.of(CPU, ALL, 2));
        PowerDraw psys = PowerDraw.of(PowerDraw.Part.of(PLATFORM, ALL, 40));

        PowerDraw sum = intel.plus(amd).plus(psys).plus(intel);

        assertEquals(List.of(
            new PowerDraw.Part(Set.of(CPU, MEMORY), ALL, 6),
            PowerDraw.Part.of(CPU, ALL, 2),
            PowerDraw.Part.of(PLATFORM, ALL, 40)
        ), sum.parts());
        assertEquals(48.0, sum.totalWatts());
        assertEquals(Set.of(CPU, MEMORY, PLATFORM), sum.coverage());
    }

    @Test
    void parts_ofDistinctHardwareOrShares_coexist()
    {
        PowerDraw platform = PowerDraw.of(PowerDraw.Part.of(PLATFORM, ACTIVE_ONLY, 50), PowerDraw.Part.of(PLATFORM, IDLE_ONLY, 120));
        PowerDraw split = PowerDraw.of(
            PowerDraw.Part.of(CPU, ACTIVE_ONLY, 10),
            PowerDraw.Part.of(MEMORY, ACTIVE_ONLY, 2),
            PowerDraw.Part.of(GPU, IDLE_ONLY, 40),
            PowerDraw.Part.of(CPU, IDLE_ONLY, 14)
        );

        assertEquals(170.0, platform.totalWatts());
        assertEquals(66.0, split.totalWatts());
    }

    @Test
    void part_rejectsNegativeOrMissingValues()
    {
        assertThrows(IllegalArgumentException.class, () -> PowerDraw.Part.of(CPU, ACTIVE_ONLY, -1));
        assertThrows(IllegalArgumentException.class, () -> PowerDraw.Part.of(CPU, ACTIVE_ONLY, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new PowerDraw.Part(Set.of(), ACTIVE_ONLY, 1));
    }

    @Test
    void plus_addsUpAlikePartsAndKeepsTheOthers()
    {
        PowerDraw first = PowerDraw.of(PowerDraw.Part.of(CPU, ACTIVE_ONLY, 10), PowerDraw.Part.of(MEMORY, ACTIVE_ONLY, 2));
        PowerDraw second = PowerDraw.of(PowerDraw.Part.of(CPU, ACTIVE_ONLY, 5), PowerDraw.Part.of(GPU, ACTIVE_ONLY, 100));

        PowerDraw sum = first.plus(second);

        assertEquals(List.of(
            PowerDraw.Part.of(CPU, ACTIVE_ONLY, 15),
            PowerDraw.Part.of(MEMORY, ACTIVE_ONLY, 2),
            PowerDraw.Part.of(GPU, ACTIVE_ONLY, 100)
        ), sum.parts());
        assertEquals(first, first.plus(PowerDraw.NONE));
    }

    @Test
    void times_scalesEveryPart()
    {
        PowerDraw draw = PowerDraw.of(PowerDraw.Part.of(CPU, ACTIVE_ONLY, 10), PowerDraw.Part.of(CPU, IDLE_ONLY, 4));

        assertEquals(PowerDraw.of(PowerDraw.Part.of(CPU, ACTIVE_ONLY, 5), PowerDraw.Part.of(CPU, IDLE_ONLY, 2)), draw.times(0.5));
    }

    /* The host persists this JSON: a bare array, the components in declaration order */
    @Test
    void json_isTheListOfParts() throws Exception
    {
        PowerDraw draw = PowerDraw.of(new PowerDraw.Part(Set.of(MEMORY, CPU), ALL, 12.5));

        String json = MAPPER.writeValueAsString(draw);

        assertEquals("[{\"covers\":[\"CPU\",\"MEMORY\"],\"state\":\"ALL\",\"watts\":12.5}]", json);
        assertEquals(draw, MAPPER.readValue(json, PowerDraw.class));
    }
}
