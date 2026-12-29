package tech.illuin.wombat.module.ovhcloud;

import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.ReferentialFactory;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.module.ovhcloud.connector.OVHCloudClientConfig;
import tech.illuin.wombat.module.ovhcloud.referential.OVHCloudReferential;

import java.util.Optional;

import static tech.illuin.wombat.module.ovhcloud.OVHCloudSettings.DEFAULT;

/**
 * Lists the instance types of OVHcloud's Public Cloud catalog as a vocabulary, and provides no other component.
 */
public class OVHCloudModule implements WombatModule
{
    public static final FamilyType TYPE = FamilyType.of("tech.illuin", "wombat-module", "ovhcloud", ServiceFamily.KUBERNETES_CONTAINER);

    /** OVHcloud itself, and the instance types of its Public Cloud catalog */
    public static final Vocabulary VOCABULARY = Vocabulary.of("ovhcloud");

    @Override
    public FamilyType type()
    {
        return TYPE;
    }

    @Override
    public Optional<String> description()
    {
        return Optional.of("""
            Lists the instance types of the [OVHcloud](https://www.ovhcloud.com) Public Cloud catalog with their specifications, for users to pick from.

            [Module documentation](https://illuin-tech.github.io/wombat-core/#/doc/module/ovhcloud)\
            """);
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return Optional.of(OVHCloudSettings.class);
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return Optional.of(services -> {
            OVHCloudSettings settings = services.settings(TYPE, OVHCloudSettings.class).orElse(DEFAULT);
            return new OVHCloudReferential(OVHCloudClientConfig.create(settings.uri(), settings.proxyUrl()));
        });
    }
}
