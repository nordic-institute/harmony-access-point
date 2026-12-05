package eu.domibus.property;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.property.DomibusPropertiesPropertySource;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

import java.util.Set;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY;

public class HarmonyNativeTierPrecedenceIT extends AbstractTomcatTestIT {

    private static final String OPERATOR_TIER_KEY = "domibus.ui.support.team.email";
    private static final String DEFAULT_TIER_KEY = "domibus.dynamicdiscovery.lookup.cache.ttl";
    private static final String BAG_ONLY_KEY = "domibus.msh.messageid.suffix";
    private static final String FETCH_SIZE_KEY = DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY + ".hibernate.jdbc.fetch_size";

    @Autowired
    CacheManager cacheManager;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    HarmonyPropertyStore harmonyPropertyStore;

    @Autowired
    ConfigurableEnvironment configurableEnvironment;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    Domain defaultDomain = new Domain("default", "Default");

    @BeforeEach
    void readThroughTheLadderAndNotTheCache() {
        domainContextProvider.setCurrentDomain(defaultDomain);
        clearPropertyCache();
    }

    @AfterEach
    void dropTheStoredRow() {
        harmonyPropertyStore.deleteRow(defaultDomain, DEFAULT_TIER_KEY);
        harmonyPropertyStore.refreshSnapshot();
        clearPropertyCache();
    }

    @Test
    void anOperatorFeedOutranksTheWarBag() {
        Assertions.assertEquals("harmony.operator.tier@example.org", domibusPropertyProvider.getProperty(OPERATOR_TIER_KEY));
        Assertions.assertNotEquals("harmony.operator.tier@example.org", warBagValue(OPERATOR_TIER_KEY),
                "the bag must carry a different value, or the assertion above would prove nothing");
    }

    @Test
    void aDefaultFeedOutranksTheWarBag() {
        Assertions.assertEquals("1234", domibusPropertyProvider.getProperty(DEFAULT_TIER_KEY));
        Assertions.assertEquals("3600", warBagValue(DEFAULT_TIER_KEY));
    }

    @Test
    void aStoredRowOutranksADefaultFeed() {
        harmonyPropertyStore.saveRow(defaultDomain, DEFAULT_TIER_KEY, "999");
        harmonyPropertyStore.refreshSnapshot();
        clearPropertyCache();

        Assertions.assertEquals("999", domibusPropertyProvider.getProperty(DEFAULT_TIER_KEY));
    }

    @Test
    void theWarBagServesWhatNoTierFeeds() {
        Assertions.assertEquals(warBagValue(BAG_ONLY_KEY), domibusPropertyProvider.getProperty(BAG_ONLY_KEY));
    }

    /**
     * The JPA properties are discovered by enumeration under their prefix and handed to Hibernate:
     * an operator feed of the fetch size is found under its key, served, and is the fetch size the
     * session factory runs with, which no carrier-only enumeration could deliver.
     */
    @Test
    void anOperatorFeedOfAJpaPropertyIsFoundByEnumerationAndReachesTheSessionFactory() {
        Set<String> jpaProperties = domibusPropertyProvider.filterPropertyNames(
                name -> name.startsWith(DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY + "."));

        Assertions.assertTrue(jpaProperties.contains(FETCH_SIZE_KEY), jpaProperties.toString());
        Assertions.assertEquals("77", domibusPropertyProvider.getProperty(FETCH_SIZE_KEY));
        Assertions.assertNull(warBagValue(FETCH_SIZE_KEY), "the bag must not carry the key, or the enumeration would prove nothing");
        Assertions.assertEquals(77, entityManagerFactory.unwrap(SessionFactoryImplementor.class)
                .getSessionFactoryOptions().getJdbcFetchSize());
    }

    private String warBagValue(String propertyName) {
        PropertySource<?> warBag = configurableEnvironment.getPropertySources()
                .get(DomibusPropertiesPropertySource.NAME);
        Object value = warBag == null ? null : warBag.getProperty(propertyName);
        return value == null ? null : value.toString();
    }

    private void clearPropertyCache() {
        cacheManager.getCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE).clear();
    }
}
