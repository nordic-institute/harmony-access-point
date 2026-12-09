package eu.domibus.core.spring;

import eu.domibus.core.property.DomibusPropertiesPropertySource;
import eu.domibus.core.property.HarmonyMultitenancyDetermination;
import eu.domibus.core.property.PropertyProviderHelper;
import eu.domibus.core.property.env.HarmonyBootstrapRead;
import eu.domibus.core.property.env.HarmonyEnvironmentPropertySource;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.store.HarmonyStoredPropertySource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MAIL_SMTP_PASSWORD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyLadderOrderTest {

    private static final String FETCH_SIZE = DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY + ".hibernate.jdbc.fetch_size";

    @TempDir
    Path tempDir;

    @Test
    void theLadderOrderIsSystemPropertiesCuratedEnvironmentStoreDefaultsFactoryBag() {
        StandardEnvironment environment = configureEnvironment(standardProvenance(Map.of(), Map.of()));
        MutablePropertySources sources = environment.getPropertySources();

        PropertySource<?> systemProperties = sources.get(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        PropertySource<?> curated = sources.get(HarmonyEnvironmentPropertySource.CURATED_NAME);
        PropertySource<?> systemEnvironment = sources.get(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        PropertySource<?> store = sources.get(HarmonyStoredPropertySource.NAME);
        PropertySource<?> defaults = sources.get(HarmonyEnvironmentPropertySource.DEFAULTS_NAME);
        PropertySource<?> factoryBag = sources.get(DomibusPropertiesPropertySource.NAME);

        // every source is registered (none silently dropped by the add* sequence)
        assertNotNull(systemProperties);
        assertNotNull(curated);
        assertNotNull(systemEnvironment);
        assertNotNull(store);
        assertNotNull(defaults);
        assertNotNull(factoryBag);
        // the store is the only local state, with no runtime overlay above the ladder
        assertTrue(sources.stream().map(PropertySource::getName).noneMatch(name -> name.startsWith("updated")));

        // the exact resolution order, highest precedence (lowest index) to lowest
        assertTrue(sources.precedenceOf(systemProperties) < sources.precedenceOf(curated));
        assertTrue(sources.precedenceOf(curated) < sources.precedenceOf(systemEnvironment));
        assertTrue(sources.precedenceOf(systemEnvironment) < sources.precedenceOf(store));
        assertTrue(sources.precedenceOf(store) < sources.precedenceOf(defaults));
        assertTrue(sources.precedenceOf(defaults) < sources.precedenceOf(factoryBag));

        // the store registers with the rows the caller read before the context existed
        assertEquals("stored", store.getProperty("domibus.stored.key"));
    }

    /**
     * The JPA properties are discovered by enumeration under their prefix: an OPERATOR feed for
     * the fetch size is found by the enumerating helper under its key and served from the curated
     * tier, which a first-valid lookup over carriers would never answer.
     */
    @Test
    void anOperatorFeedIsFoundByTheEnumeratingHelperUnderItsKeyAndServed() {
        HarmonyProvenance provenance = HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(Map.of(HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_FETCH_SIZE:" + FETCH_SIZE)),
                Map.of("HARMONY_DB_FETCH_SIZE", "50", "DOMIBUS_ENTITYMANAGERFACTORY_JPAPROPERTY_HIBERNATE_JDBC_FETCH_SIZE", "50"),
                Map.of());
        StandardEnvironment environment = configureEnvironment(provenance);
        EnumeratingHelper helper = new EnumeratingHelper(environment,
                HarmonyMultitenancyDetermination.fromBootstrap(new HarmonyBootstrapRead(provenance)));

        Set<String> jpaProperties = helper.names(name -> name.startsWith(DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY + "."));

        assertEquals(Set.of(FETCH_SIZE), jpaProperties);
        assertEquals("50", environment.getProperty(FETCH_SIZE));
        assertEquals(Channel.OPERATOR, provenance.governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, FETCH_SIZE)
                .orElseThrow().channel());
    }

    /**
     * Value and lock asserted together: an operator feed serves its value and locks, because the
     * two questions never collapse into one.
     */
    @Test
    void valueAndLockAgreeForADeclaredValue() {
        HarmonyProvenance provenance = standardProvenance(
                Map.of("HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op"), Map.of());
        StandardEnvironment environment = configureEnvironment(provenance);

        assertEquals("jdbc:op", environment.getProperty("domibus.datasource.url"));
        Feed declared = provenance.governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, "domibus.datasource.url").orElseThrow();
        assertEquals(Channel.OPERATOR, declared.channel());
        assertTrue(declared.aboveStore());
    }

    /**
     * The discriminating control for the byte contract: a companion naming a file of two line
     * feeds above a stored row holding another value reads the empty string and never the row,
     * so a direct empty value and a blank companion select the same thing.
     */
    @Test
    void aBlankCompanionIsAPresentEmptyPasswordAboveAStoredRow() throws IOException {
        Path blank = tempDir.resolve("mail.password");
        Files.writeString(blank, "\n\n", StandardCharsets.UTF_8);
        HarmonyProvenance provenance = HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(Map.of(HarmonyProvenance.OPERATOR_INDEX,
                        "HARMONY_MAIL_SMTP_PASSWORD_FILE:" + DOMIBUS_MAIL_SMTP_PASSWORD)),
                Map.of("HARMONY_MAIL_SMTP_PASSWORD_FILE", blank.toString()), Map.of());
        StandardEnvironment environment = configureEnvironment(provenance);
        installStore(environment, Map.of(DOMIBUS_MAIL_SMTP_PASSWORD, "the-stored-password"));

        assertEquals("", environment.getProperty(DOMIBUS_MAIL_SMTP_PASSWORD));
    }

    private static HarmonyProvenance standardProvenance(Map<String, String> environment, Map<String, String> systemProperties) {
        return HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(Map.of(
                        HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_URL:domibus.datasource.url",
                        HarmonyProvenance.DEFAULT_INDEX, "HARMONY_POOL_MAX:domibus.pool.max")),
                environment, systemProperties);
    }

    /** Runs the real property-source configuration over a provenance built from fixture indexes. */
    private static StandardEnvironment configureEnvironment(HarmonyProvenance provenance) {
        DomibusPropertiesPropertySource factoryBag =
                new DomibusPropertiesPropertySource(DomibusPropertiesPropertySource.NAME, new Properties());
        StandardEnvironment environment = new StandardEnvironment();
        new DomibusApplicationInitializerHelper().configurePropertySources(environment, factoryBag, provenance);
        installStore(environment, Map.of("domibus.stored.key", "stored"));
        return environment;
    }

    /** The root context's refresh installs the first snapshot in production: the fixtures install it here. */
    private static void installStore(StandardEnvironment environment, Map<String, String> globalRows) {
        Map<String, Object> effective = new LinkedHashMap<>();
        Map<String, HarmonyStoredPropertySource.StoredRow> inventory = new LinkedHashMap<>();
        globalRows.forEach((key, value) -> {
            effective.put(key, value);
            inventory.put(key, new HarmonyStoredPropertySource.StoredRow(HarmonyPropertyScope.GLOBAL_SENTINEL, key, value));
        });
        HarmonyStoredPropertySource store = (HarmonyStoredPropertySource) environment.getPropertySources()
                .get(HarmonyStoredPropertySource.NAME);
        store.install(new HarmonyStoredPropertySource.Snapshot(effective, inventory));
    }

    /** The production enumeration, reached through the helper's own protected method. */
    private static final class EnumeratingHelper extends PropertyProviderHelper {

        private EnumeratingHelper(StandardEnvironment environment, HarmonyMultitenancyDetermination determination) {
            super(environment, determination);
        }

        private Set<String> names(Predicate<String> predicate) {
            return filterPropertyNames(predicate);
        }
    }
}
