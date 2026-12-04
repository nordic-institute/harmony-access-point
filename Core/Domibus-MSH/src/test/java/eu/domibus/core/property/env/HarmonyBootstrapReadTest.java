package eu.domibus.core.property.env;

import eu.domibus.api.multitenancy.DomainService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class HarmonyBootstrapReadTest {

    private static final String PKCS11_ENABLED_KEY = "domibus.extension.iam.pkcs11.enabled";
    private static final String GENERAL_SCHEMA_KEY = DomainService.GENERAL_SCHEMA_PROPERTY;
    private static final String PASSWORD_KEY = "domibus.datasource.password";
    private static final String POOL_KEY = "domibus.datasource.maxPoolSize";
    private static final String POOL_CARRIER = "DOMIBUS_DATASOURCE_MAXPOOLSIZE";

    @TempDir
    Path tempDir;

    @AfterEach
    public void clearBootstrapOverrides() {
        System.clearProperty(PKCS11_ENABLED_KEY);
        System.clearProperty(GENERAL_SCHEMA_KEY);
        System.clearProperty(POOL_KEY);
    }

    private HarmonyBootstrapRead reads(String operatorIndex, String defaultIndex, Map<String, String> environment) {
        Map<String, String> indexes = new HashMap<>();
        if (operatorIndex != null) {
            indexes.put(HarmonyProvenance.OPERATOR_INDEX, operatorIndex);
        }
        if (defaultIndex != null) {
            indexes.put(HarmonyProvenance.DEFAULT_INDEX, defaultIndex);
        }
        return new HarmonyBootstrapRead(HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(indexes), environment, Map.of()));
    }

    private HarmonyBootstrapRead reads() {
        return reads(null, null, Map.of());
    }

    @Test
    public void value_readsTheFactoryBagWhenNoRawFeedExists() {
        PropertySource<?> bag = new MapPropertySource("bag", Map.of(PKCS11_ENABLED_KEY, "false"));

        Assertions.assertEquals("false", reads().value(bag, PKCS11_ENABLED_KEY));
    }

    @Test
    public void value_honorsARawFeedOverTheFactoryBag() {
        PropertySource<?> bag = new MapPropertySource("bag", Map.of(PKCS11_ENABLED_KEY, "false"));
        System.setProperty(PKCS11_ENABLED_KEY, "true");

        // a raw feed the operator sets must be honored here exactly as the resolution ladder
        // honors it after context start, or infrastructure and property keying would diverge
        Assertions.assertEquals("true", reads().value(bag, PKCS11_ENABLED_KEY));
    }

    @Test
    public void view_appliesTheSameDisciplinePerRead() {
        PropertySource<?> bag = new MapPropertySource("bag",
                Map.of(PKCS11_ENABLED_KEY, "false", GENERAL_SCHEMA_KEY, "bag_schema"));
        System.setProperty(GENERAL_SCHEMA_KEY, "raw_schema");

        PropertySource<?> view = reads().view(bag);

        Assertions.assertEquals("raw_schema", view.getProperty(GENERAL_SCHEMA_KEY));
        Assertions.assertEquals("false", view.getProperty(PKCS11_ENABLED_KEY));
    }

    @Test
    public void value_servesACompanionDeliveredSecretBeforeTheContextExists() throws IOException {
        // the deb installer publishes the database password as a pointer on every install: a
        // pre-context read sees the file the ladder will serve
        Path secret = tempDir.resolve("db.password");
        Files.writeString(secret, "p@ss word\n", StandardCharsets.UTF_8);
        HarmonyBootstrapRead reads = reads("HARMONY_DB_PASSWORD_FILE:" + PASSWORD_KEY, null,
                Map.of("HARMONY_DB_PASSWORD_FILE", secret.toString()));
        PropertySource<?> bag = new MapPropertySource("bag", Map.of(PASSWORD_KEY, "factory"));

        Assertions.assertEquals("p@ss word", reads.value(bag, PASSWORD_KEY));
    }

    @Test
    public void value_servesAPublishedDefaultBelowARawFeedAndAboveTheFloor() {
        // a catalog default the bootstrap published sits below -D and above the factory bag in the
        // ladder: the pre-context read ranks it the same way
        // the bootstrap exports the default variable beside the carrier it published for the key
        HarmonyBootstrapRead reads = reads(null, "HARMONY_DB_POOL_MAX_SIZE:" + POOL_KEY,
                Map.of("HARMONY_DB_POOL_MAX_SIZE", "20", POOL_CARRIER, "20"));
        PropertySource<?> bag = new MapPropertySource("bag", Map.of(POOL_KEY, "10"));

        Assertions.assertEquals("20", reads.value(bag, POOL_KEY));

        System.setProperty(POOL_KEY, "30");
        Assertions.assertEquals("30", reads.value(bag, POOL_KEY));
    }
}
