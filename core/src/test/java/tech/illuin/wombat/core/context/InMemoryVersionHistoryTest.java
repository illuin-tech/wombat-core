package tech.illuin.wombat.core.context;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.Settings;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InMemoryVersionHistoryTest
{
    private static final AssetType TYPE = AssetType.of("tech.illuin", "wombat-module", "test", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final TimeRange RANGE = new TimeRange(T0, T0.plusSeconds(3_600));
    private static final ResolvedProfile RESOLVED = new ResolvedProfile(new TestProfile("resolved"), null, List.of());

    @Test
    void inferred_tellsTheLastSubmission_overAllTime()
    {
        InMemoryVersionHistory history = new InMemoryVersionHistory();
        Asset asset = asset(new TestInferable("hints"));

        history.submit(asset, new ResolvedProfile(new TestProfile("before"), null, List.of()), T0);
        history.submit(asset, RESOLVED, T0.plusSeconds(60));

        assertEquals(Optional.of(RESOLVED), history.inferred(asset, RANGE).at(new TimeRange(T0.minusSeconds(3_600), T0)));
        assertEquals(Optional.of(RESOLVED), history.inferred(asset, RANGE).latest());
    }

    @Test
    void inferred_tellsNothing_beforeAnySubmission()
    {
        assertEquals(Optional.empty(), new InMemoryVersionHistory().inferred(asset(new TestInferable("hints")), RANGE).latest());
    }

    @Test
    void inferred_tellsNothing_onceTheDeclaredProfileChanged()
    {
        InMemoryVersionHistory history = new InMemoryVersionHistory();
        history.submit(asset(new TestInferable("hints")), RESOLVED, T0);

        assertEquals(Optional.empty(), history.inferred(asset(new TestInferable("other hints")), RANGE).latest());
        assertEquals(Optional.empty(), history.inferred(asset(new TestProfile("declared")), RANGE).latest());
    }

    private static Asset asset(Profile profile)
    {
        return Asset.of(AssetIdentity.of("a1", "env", TYPE), TYPE, profile, Settings.NONE);
    }

    private record TestInferable(String hints) implements InferableProfile {}

    private record TestProfile(String name) implements Profile {}
}
