package tech.illuin.wombat.module;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatModule;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.node.ObjectNode;

import java.util.Collection;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Reads and writes an {@link Asset} as {@code {id, environmentId, type, profile, settings}}: its type names the module
 * whose profile and settings classes read the last two, which Jackson cannot do from annotations alone. The app's
 * mappers hold the same module.
 */
final class AssetJson extends SimpleModule
{
    /* An asset's other keys are its identity's, the kebab-case one included for YAML and for rows persisted before 0.15 */
    private static final Set<String> IDENTITY_KEYS = Set.of("id", "environmentId", "environment-id", "type");

    AssetJson(Collection<WombatModule> modules)
    {
        super("asset-json");
        Map<String, WombatModule> byType = modules.stream()
            .filter(module -> module.profileClass().isPresent())
            .collect(Collectors.toMap(module -> module.type().name(), Function.identity()));
        this.addDeserializer(Asset.class, new Reader(byType));
        this.addSerializer(Asset.class, new Writer());
    }

    /** For the modules the service loader finds, as the app has them. */
    static AssetJson all()
    {
        return new AssetJson(StreamSupport.stream(ServiceLoader.load(WombatModule.class).spliterator(), false).toList());
    }

    private static final class Reader extends ValueDeserializer<Asset>
    {
        private final Map<String, WombatModule> modules;

        Reader(Map<String, WombatModule> modules)
        {
            this.modules = modules;
        }

        @Override
        public Asset deserialize(JsonParser parser, DeserializationContext context)
        {
            JsonNode tree = context.readTree(parser);
            if (!(tree instanceof ObjectNode node))
                return context.reportInputMismatch(Asset.class, "An asset is an object, not %s", tree.getNodeType());

            JsonNode profile = node.remove("profile");
            JsonNode settings = node.remove("settings");
            for (String key : node.propertyNames())
            {
                if (!IDENTITY_KEYS.contains(key))
                    return context.reportInputMismatch(Asset.class, "Unknown property '%s' of an asset: its settings go under 'settings'", key);
            }
            AssetIdentity identity = context.readTreeAsValue(node, AssetIdentity.class);
            WombatModule module = this.modules.get(identity.assetType());
            if (module == null)
                return context.reportInputMismatch(Asset.class, "Unknown asset-type %s of asset %s", identity.assetType(), identity.id());
            if (profile == null || profile.isNull())
                return context.reportInputMismatch(Asset.class, "Asset %s declares no profile", identity.id());

            return new Asset(
                identity,
                (AssetType) module.type(),
                context.readTreeAsValue(profile, module.profileClass().orElseThrow()),
                this.settings(module, identity, settings, context)
            );
        }

        private Settings settings(WombatModule module, AssetIdentity identity, JsonNode settings, DeserializationContext context)
        {
            if (module.settingsClass().isEmpty())
            {
                if (settings == null || settings.isNull())
                    return Settings.NONE;
                return context.reportInputMismatch(Asset.class, "Asset %s sets settings, but its asset-type %s takes none", identity.id(), identity.assetType());
            }
            JsonNode given = settings == null || settings.isNull() ? context.getNodeFactory().objectNode() : settings;
            return context.readTreeAsValue(given, module.settingsClass().get());
        }
    }

    private static final class Writer extends ValueSerializer<Asset>
    {
        @Override
        public void serialize(Asset asset, JsonGenerator generator, SerializationContext context)
        {
            generator.writeStartObject(asset);
            for (Map.Entry<String, JsonNode> entry : context.<JsonNode>valueToTree(asset.identity()).properties())
            {
                generator.writeName(entry.getKey());
                generator.writeTree(entry.getValue());
            }
            generator.writeName("profile");
            context.writeValue(generator, asset.profile());
            if (asset.settings() != Settings.NONE)
            {
                generator.writeName("settings");
                context.writeValue(generator, asset.settings());
            }
            generator.writeEndObject();
        }
    }
}
