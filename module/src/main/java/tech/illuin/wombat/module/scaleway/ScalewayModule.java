package tech.illuin.wombat.module.scaleway;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.scaleway.connector.ScalewayClientConfig;
import tech.illuin.wombat.module.scaleway.referential.ScalewayReferential;

import java.util.Optional;

import static tech.illuin.wombat.module.scaleway.ScalewaySettings.DEFAULT;

/**
 * Lists the instance types of Scaleway's product catalog as a vocabulary, and provides no other component.
 */
public class ScalewayModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "scaleway", ServiceFamily.KUBERNETES_CONTAINER);

    /** Scaleway itself, and the instance types of its product catalog */
    public static final Vocabulary VOCABULARY = Vocabulary.of("scaleway");

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Lists the instance types of the [Scaleway](https://www.scaleway.com) product catalog with their specifications, for users to pick from.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/scaleway)\
            """);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(ScalewaySettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> {
            ScalewaySettings settings = services.settings(TYPE, ScalewaySettings.class).orElse(DEFAULT);
            return new ScalewayReferential(ScalewayClientConfig.create(settings.uri(), settings.proxyUrl()));
        });
    }
}
