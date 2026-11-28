package tech.illuin.wombat.module.conformance;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaServerImpactRequest;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClient;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaImpactResponse;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaCloudInstanceImpactRequest;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaUsage;
import tech.illuin.wombat.module.boavizta.connector.model.BoaviztaServerProvider;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationRequest;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClientConfig;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClientConfig;
import tech.illuin.wombat.module.conformance.canonical.CanonicalBoavizta;
import tech.illuin.wombat.module.conformance.canonical.CanonicalEcologits;
import tech.illuin.wombat.module.conformance.canonical.CanonicalImpacts;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Wombat's clients and the canonical engines read the same figures for the same request, so that any gap the conformance
 * tests find lies in Wombat's calculation, not in the plumbing.
 */
@Tag("conformance")
class SidecarSmokeTest
{
    /* Wombat's client reads floats */
    private static final double FLOAT = 1e-6;

    @Test
    void readsTheVersionsTheImagesEmbed()
    {
        assertNotEquals("unknown", ConformanceSidecars.boaviztaVersion());
        assertNotEquals("unknown", ConformanceSidecars.ecologitsVersion());
    }

    @Test
    void wombatsBoaviztaClientReadsWhatBoaviztaSends()
    {
        BoaviztaImpactResponse wombat = BoaviztaClientConfig.create(ConformanceSidecars.boaviztaUri().toString(), null).getInstanceImpact(
            true,
            8760,
            Set.of("gwp", "adp", "pe"),
            new BoaviztaCloudInstanceImpactRequest(
                BoaviztaServerProvider.aws,
                "c5.2xlarge",
                new BoaviztaUsage("FRA", List.of(new BoaviztaUsage.LoadSegment(100, 30.0)))
            )
        );
        CanonicalImpacts canonical = new CanonicalBoavizta(ConformanceSidecars.boaviztaUri())
            .instance("aws", "c5.2xlarge", "FRA", null, 8760, List.of(new CanonicalBoavizta.Segment(100.0, 30.0)));

        assertAll(
            () -> assertSame(canonical.gwp(), wombat.impacts().get("gwp")),
            () -> assertSame(canonical.pe(), wombat.impacts().get("pe")),
            () -> assertSame(canonical.adp(), wombat.impacts().get("adp"))
        );
    }

    /*
     * What the measured-power path relies on: given avg_power, Boavizta's use phase is that power over the duration at
     * the location's mix, and its embedded impacts are the same as with a load to model.
     */
    @Test
    void boaviztaComputesTheUsePhaseFromAMeasuredPower()
    {
        BoaviztaClient client = BoaviztaClientConfig.create(ConformanceSidecars.boaviztaUri().toString(), null);
        BoaviztaServerImpactRequest.Configuration server = new BoaviztaServerImpactRequest.Configuration(
            new BoaviztaServerImpactRequest.Configuration.CPU(2, 24, "Intel Xeon Gold 6342"),
            List.of(new BoaviztaServerImpactRequest.Configuration.RAM(8, 32)),
            null,
            null
        );

        BoaviztaImpactResponse at100 = client.getServerImpact(true, 8760, Set.of("gwp"), new BoaviztaServerImpactRequest(server, new BoaviztaUsage("FRA", null, 8760.0, 100.0, 1.0)));
        BoaviztaImpactResponse at200 = client.getServerImpact(true, 8760, Set.of("gwp"), new BoaviztaServerImpactRequest(server, new BoaviztaUsage("FRA", null, 8760.0, 200.0, 1.0)));
        BoaviztaImpactResponse loaded = client.getServerImpact(true, 8760, Set.of("gwp"), new BoaviztaServerImpactRequest(server, new BoaviztaUsage("FRA", List.of(new BoaviztaUsage.LoadSegment(100, 50.0)), 8760.0)));

        /* Boavizta rounds each figure to its significant digits */
        assertEquals(2 * at100.impacts().get("gwp").use().value(), at200.impacts().get("gwp").use().value(), at200.impacts().get("gwp").use().value() * 0.01);
        assertEquals(loaded.impacts().get("gwp").embedded().value(), at100.impacts().get("gwp").embedded().value(), FLOAT);
        assertEquals(100.0, at100.verbose().avgPower().value(), FLOAT);
    }

    @Test
    void wombatsEcologitsClientReadsWhatEcologitsSends()
    {
        EcologitsEstimationResponse.Impacts wombat = EcologitsClientConfig.create(ConformanceSidecars.ecologitsUri().toString(), null).estimate(
            new EcologitsEstimationRequest(EcologitsEstimationRequest.Provider.openai, "gpt-4o", 300, "FRA")
        ).impacts();
        CanonicalImpacts canonical = new CanonicalEcologits(ConformanceSidecars.ecologitsUri())
            .request("openai", "gpt-4o", 300, "FRA");

        assertAll(
            () -> assertSame(canonical.gwp(), wombat.embodied().gwp(), wombat.usage().gwp()),
            () -> assertSame(canonical.pe(), wombat.embodied().pe(), wombat.usage().pe()),
            () -> assertSame(canonical.adp(), wombat.embodied().adpe(), wombat.usage().adpe())
        );
    }

    private static void assertSame(CanonicalImpacts.Phases expected, BoaviztaImpactResponse.Impact actual)
    {
        assertEquals(expected.unit(), actual.unit());
        assertEquals(expected.embedded(), actual.embedded().value(), Math.abs(expected.embedded()) * FLOAT);
        assertEquals(expected.use(), actual.use().value(), Math.abs(expected.use()) * FLOAT);
    }

    private static void assertSame(CanonicalImpacts.Phases expected, EcologitsEstimationResponse.Metric embodied, EcologitsEstimationResponse.Metric usage)
    {
        assertEquals(expected.unit(), usage.unit());
        assertEquals(expected.embedded(), EcologitsEstimationResponse.Metric.mean(embodied), Math.abs(expected.embedded()) * FLOAT);
        assertEquals(expected.use(), EcologitsEstimationResponse.Metric.mean(usage), Math.abs(expected.use()) * FLOAT);
    }
}
