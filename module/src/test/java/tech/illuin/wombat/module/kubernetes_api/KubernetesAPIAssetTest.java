package tech.illuin.wombat.module.kubernetes_api;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.jsontype.NamedType;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.BareServerProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.ServerProvider;
import tech.illuin.wombat.module.kubernetes_api.profile.InferredBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.InferredCloudServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;
import tech.illuin.wombat.module.kubernetes_api.profile.ResourceAmount;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class KubernetesAPIAssetTest
{
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules()
        .registerSubtypes(new NamedType(KubernetesAPIAsset.class, KubernetesAPIModule.TYPE.name())).build();
    private static final ObjectMapper YAML = YAMLMapper.builder().findAndAddModules().propertyNamingStrategy(PropertyNamingStrategies.KEBAB_CASE)
        .registerSubtypes(new NamedType(KubernetesAPIAsset.class, KubernetesAPIModule.TYPE.name())).build();

    @Test
    void anAssetDeclaresTheKubeconfigItNeeds()
    {
        assertEquals(Set.of("KUBECONFIG_PROD"), asset("KUBECONFIG_PROD").requiredSecretKeys());
    }

    @Test
    void anAssetWithoutAuthIsRejected()
    {
        // Assets persisted with a kubeconfig path load without a key: surfacing it at startup beats a failing source.
        KubernetesAPIAsset asset = asset(null);
        IllegalStateException e = assertThrows(IllegalStateException.class, asset::requiredSecretKeys);

        assertTrue(e.getMessage().contains("auth"), e.getMessage());
    }

    @Test
    void aServiceAccountAssetNeedsNoSecret()
    {
        assertEquals(Set.of(), serviceAccount().requiredSecretKeys());
    }

    /* The app validates what its API receives: an asset without auth, or a kubeconfig auth without key, cannot be polled. */
    @Test
    void anAssetWithoutAuthIsInvalid()
    {
        try (ValidatorFactory factory = Validation.byDefaultProvider().configure().messageInterpolator(new ParameterMessageInterpolator()).buildValidatorFactory())
        {
            Validator validator = factory.getValidator();

            assertEquals(1, validator.validate(asset(null)).size());
            assertEquals(1, validator.validate(withAuth(new KubernetesAPIKubeconfigAuth(null))).size());
            assertEquals(Set.of(), validator.validate(asset("KUBECONFIG_PROD")));
            assertEquals(Set.of(), validator.validate(serviceAccount()));
        }
    }

    @Test
    void anInferredProfileKeepsTheAuth()
    {
        KubernetesAPIAsset inferred = serviceAccount()
            .withProfile(new InferredCloudServerProfile(ServerProvider.aws, "m5.xlarge", Country.WORLD, Lifetime.ofYears(5), 3, KubernetesProfileOrigin.NODES, List.of()));

        assertEquals(new KubernetesAPIServiceAccountAuth(), inferred.auth());
    }

    @Test
    void theAuthIsRead() throws IOException
    {
        assertEquals(new KubernetesAPIKubeconfigAuth(SecretKey.of("KUBECONFIG_PROD"), Optional.of("prod")), read(JSON, """
            {"id": "k", "environmentId": "env", "type": "%s", "auth": {"type": "kubeconfig", "key": "KUBECONFIG_PROD", "context": "prod"}}""".formatted(KubernetesAPIModule.TYPE.name())).auth()
        );
        assertEquals(new KubernetesAPIServiceAccountAuth(), read(YAML, """
            id: k
            environment-id: env
            type: %s
            auth:
              type: service-account
            """.formatted(KubernetesAPIModule.TYPE.name())).auth()
        );
    }

    /* Assets written before auth, persisted by the app or in provisioning files, are read as kubeconfig ones. */
    @Test
    void aLegacyKubeconfigKeyIsReadAsAKubeconfigAuth() throws IOException
    {
        KubernetesAPIKubeconfigAuth expected = new KubernetesAPIKubeconfigAuth(SecretKey.of("KUBECONFIG_PROD"), Optional.of("prod"));

        KubernetesAPIAsset json = read(JSON, """
            {"id": "k", "environmentId": "env", "type": "%s", "kubeconfigKey": "KUBECONFIG_PROD", "context": "prod", "readTimeout": "PT10S"}""".formatted(KubernetesAPIModule.TYPE.name()));
        KubernetesAPIAsset yaml = read(YAML, """
            id: k
            environment-id: env
            type: %s
            kubeconfig-key: KUBECONFIG_PROD
            context: prod
            read-timeout: PT10S
            """.formatted(KubernetesAPIModule.TYPE.name()));

        assertEquals(expected, json.auth());
        assertEquals(json, yaml);
        assertEquals(Optional.of(Duration.ofSeconds(10)), json.readTimeout());
    }

    /* Only the auth is written, so a legacy asset is migrated the next time it is saved. */
    @Test
    void onlyTheAuthIsWritten()
    {
        JsonNode json = JSON.valueToTree(asset("KUBECONFIG_PROD"));
        JsonNode yaml = YAML.valueToTree(asset("KUBECONFIG_PROD"));

        assertEquals("kubeconfig", json.at("/auth/type").asText());
        assertEquals("KUBECONFIG_PROD", json.at("/auth/key").asText());
        assertFalse(json.has("kubeconfigKey") || json.has("context"), json.toString());
        assertTrue(json.has("readTimeout") && yaml.has("read-timeout"), json + " " + yaml);
        assertFalse(yaml.has("kubeconfig-key") || yaml.has("context") || yaml.has("readTimeout"), yaml.toString());
    }

    @Test
    void anAuthCannotBeMixedWithALegacyKubeconfigKey()
    {
        String json = """
            {"id": "k", "environmentId": "env", "type": "%s", "auth": {"type": "service-account"}, "%s": "prod"}""";

        for (String legacy : List.of("kubeconfigKey", "context"))
            assertThrows(JsonMappingException.class, () -> read(JSON, json.formatted(KubernetesAPIModule.TYPE.name(), legacy)), legacy);
    }

    @Test
    void omittedNamespacesMeanEveryNamespace()
    {
        assertEquals(Set.of(), asset("KUBECONFIG_PROD").namespaces());
    }

    @Test
    void anOmittedProfileIsInferred()
    {
        assertEquals(KubernetesAPIInferredProfile.DEFAULT, asset("KUBECONFIG_PROD").profile());
    }

    @Test
    void anInferredCloudProfileBecomesADeclaredOne()
    {
        KubernetesAPIAsset asset = asset("KUBECONFIG_PROD");
        KubernetesAPIAsset inferred = asset.withProfile(new InferredCloudServerProfile(ServerProvider.aws, "m5.xlarge", Country.WORLD, Lifetime.ofYears(5), 3, KubernetesProfileOrigin.NODES, List.of()));

        assertEquals(new KubernetesAPICloudProfile(ServerProvider.aws, "m5.xlarge", Country.WORLD, Lifetime.ofYears(5)), inferred.profile());
        assertEquals(asset.identity(), inferred.identity());
        assertEquals(asset.auth(), inferred.auth());
    }

    @Test
    void anInferredBareServerProfileBecomesADeclaredOne()
    {
        var profile = InferredBareServerProfile.of(new ResourceAmount(4, 16.0 * 1024 * 1024 * 1024), Country.FRANCE, Lifetime.ofYears(6), 1, KubernetesProfileOrigin.RESOURCE_QUOTAS, List.of());

        assertEquals(
            new KubernetesAPIBareServerProfile(Country.FRANCE, Lifetime.ofYears(6), new BareServerProfile.CPU(1, 2, 2, null), new BareServerProfile.RAM(1, 16), null, null, null),
            asset("KUBECONFIG_PROD").withProfile(profile).profile()
        );
    }

    @Test
    void otherProfilesAreRejected()
    {
        assertThrows(IllegalArgumentException.class, () -> asset("KUBECONFIG_PROD").withProfile(new AssetProfile() {}));
    }

    private static KubernetesAPIAsset read(ObjectMapper mapper, String asset) throws IOException
    {
        return assertInstanceOf(KubernetesAPIAsset.class, mapper.readValue(asset, Asset.class));
    }

    private static KubernetesAPIAsset serviceAccount()
    {
        return withAuth(new KubernetesAPIServiceAccountAuth());
    }

    private static KubernetesAPIAsset withAuth(KubernetesAPIAuth auth)
    {
        return new KubernetesAPIAsset(AssetIdentity.of("k", "env", KubernetesAPIModule.TYPE), auth, null, Optional.empty(), Period.ZERO, null);
    }

    private static KubernetesAPIAsset asset(String kubeconfigKey)
    {
        return new KubernetesAPIAsset(
            AssetIdentity.of("k", "env", KubernetesAPIModule.TYPE),
            SecretKey.of(kubeconfigKey), null, Optional.empty(), Optional.empty(), Period.ZERO, null
        );
    }
}
