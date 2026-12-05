package eu.domibus.property;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.store.HarmonyStoredPropertyDao;
import eu.domibus.core.property.store.HarmonyStoredPropertyEntity;
import eu.domibus.core.property.store.HarmonyStoredPropertySource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Optional;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MAIL_SMTP_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SYNCHRONIZATION_TIMEOUT;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_UI_CSV_MAX_ROWS;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_UI_TITLE_NAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HarmonyPropertyStoreServeIT extends AbstractTomcatTestIT {

    private static final String CLEARTEXT = "s3cret-mail-password";

    @Autowired
    HarmonyPropertyStore harmonyPropertyStore;

    @Autowired
    HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    @Autowired
    HarmonyEncryptionKeyFile harmonyEncryptionKeyFile;

    @Autowired
    ConfigurableEnvironment environment;

    @Autowired
    CacheManager cacheManager;

    Domain defaultDomain = new Domain("default", "Default");

    Domain red = new Domain("red", "Red");

    @BeforeEach
    public void prepare() {
        harmonyEncryptionKeyFile.provisionAtConfiguredLocation();
        domainContextProvider.setCurrentDomain(defaultDomain);
        clearPropertyCache();
    }

    @AfterEach
    public void cleanUp() {
        harmonyPropertyStore.deleteRow(red, DOMIBUS_UI_TITLE_NAME);
        harmonyPropertyStore.deleteRow(defaultDomain, DOMIBUS_UI_TITLE_NAME);
        harmonyPropertyStore.deleteRow(null, DOMIBUS_UI_CSV_MAX_ROWS);
        harmonyPropertyStore.deleteRow(null, DOMIBUS_MAIL_SMTP_PASSWORD);
        harmonyPropertyStore.deleteRow(null, DOMIBUS_SYNCHRONIZATION_TIMEOUT);
        harmonyPropertyStore.refreshSnapshot();
        domainContextProvider.setCurrentDomain(defaultDomain);
        clearPropertyCache();
    }

    /**
     * A domain write keys its own row and, after a re-read from the database, the domain still
     * reads its value: this is the restart the store exists to survive.
     */
    @Test
    public void aDomainWriteIsServedBackToThatDomainAfterARestart() {
        domibusPropertyProvider.setProperty(red, DOMIBUS_UI_TITLE_NAME, "Red Title");

        HarmonyStoredPropertyEntity row = storeRow(red.getCode(), DOMIBUS_UI_TITLE_NAME)
                .orElseThrow(() -> new AssertionError("the domain row was not written"));
        assertEquals("Red Title", row.getPropertyValue());

        simulateRestart();

        assertTrue(storeSnapshot().containsProperty(red.getCode() + "." + DOMIBUS_UI_TITLE_NAME),
                "the domain row must serve under its resolution key");
        assertEquals("Red Title", domibusPropertyProvider.getProperty(red, DOMIBUS_UI_TITLE_NAME));
    }

    /** A sibling domain never inherits it: the served key carries the owning domain. */
    @Test
    public void aDomainWriteIsNotServedToASiblingDomain() {
        domibusPropertyProvider.setProperty(red, DOMIBUS_UI_TITLE_NAME, "Red Title");
        simulateRestart();

        assertNotEquals("Red Title", domibusPropertyProvider.getProperty(defaultDomain, DOMIBUS_UI_TITLE_NAME));
        assertFalse(storeSnapshot().containsProperty(DOMIBUS_UI_TITLE_NAME),
                "a domain row must never serve under the bare name");
    }

    /**
     * The three scopes land on three keys: the default domain is a domain like any other, and a
     * global write serves bare, which is what every domain falls back to.
     */
    @Test
    public void eachScopeServesUnderItsOwnKey() {
        domibusPropertyProvider.setProperty(defaultDomain, DOMIBUS_UI_TITLE_NAME, "Default Title");
        domainContextProvider.clearCurrentDomain();
        domibusPropertyProvider.setProperty(DOMIBUS_UI_CSV_MAX_ROWS, "12345");
        domainContextProvider.setCurrentDomain(defaultDomain);

        simulateRestart();

        assertTrue(storeSnapshot().containsProperty(defaultDomain.getCode() + "." + DOMIBUS_UI_TITLE_NAME),
                "the default domain's row serves under its domain key");
        assertTrue(storeSnapshot().containsProperty(DOMIBUS_UI_CSV_MAX_ROWS),
                "a global row serves under the bare name");
        // read where a global property is read, outside any domain: under a domain, a value that
        // domain configures for itself is the more specific answer and rightly wins
        domainContextProvider.clearCurrentDomain();
        try {
            assertEquals("12345", domibusPropertyProvider.getProperty(DOMIBUS_UI_CSV_MAX_ROWS));
        } finally {
            domainContextProvider.setCurrentDomain(defaultDomain);
        }
    }

    /**
     * The deployment key covers every domain: a secret written while a keyless domain is current
     * persists encrypted and reads back under that same domain, which is what a per-domain
     * encryption context could never do.
     */
    @Test
    public void anEncryptedRowDecryptsUnderADomainThatOwnsNoKey() {
        domainContextProvider.setCurrentDomain(red);
        domibusPropertyProvider.setProperty(red, DOMIBUS_MAIL_SMTP_PASSWORD, CLEARTEXT);

        HarmonyStoredPropertyEntity row = storeRow(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_MAIL_SMTP_PASSWORD)
                .orElseThrow(() -> new AssertionError("the store row was not written"));
        assertTrue(row.getPropertyValue().startsWith("ENC("), "the row must hold the ENC(...) form");
        assertFalse(row.getPropertyValue().contains(CLEARTEXT), "no cleartext may rest in the store");

        simulateRestart();
        domainContextProvider.setCurrentDomain(red);

        assertEquals(CLEARTEXT, domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_PASSWORD));
    }

    /**
     * A write and a reset are served back by the very next read on the writing node, with no
     * cache clearing in between. The defect this refutes: the store row is written and deleted
     * under a lock-first transaction whose lock read resolves the lock wait bound through the
     * property cache while that key is already evicted, so the value the previous snapshot held
     * is cached again during the operation, and a publication that does not drop that entry
     * afterwards leaves this node serving the old value until something else evicts it.
     *
     * <p>The property is the lock wait bound itself, the one property the write path reads, so
     * the stale entry is certain on every engine and the case needs no concurrent reader. The
     * sibling cases clear the cache between the write and the read, so they cannot observe a stale
     * entry. The first read documents the starting state: the shipped default is served and the
     * cache holds it.
     */
    @Test
    public void aWriteAndAResetAreServedBackWithoutClearingTheCache() {
        assertEquals("10000", domibusPropertyProvider.getProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT));

        domibusPropertyProvider.setProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT, "3000");
        assertEquals("3000", domibusPropertyProvider.getProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT),
                "the written value must be served by the next read on this node");

        domibusPropertyProvider.resetProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT);
        assertEquals("10000", domibusPropertyProvider.getProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT),
                "the reset must be served by the next read on this node");
    }

    /** Reloads the snapshot from the database, so the next read can only be answered by a store row. */
    private void simulateRestart() {
        harmonyPropertyStore.refreshSnapshot();
        clearPropertyCache();
    }

    /**
     * Reads the row with the ambient domain cleared, the way the store does, so the general-schema
     * table is read and not a domain schema's.
     */
    private Optional<HarmonyStoredPropertyEntity> storeRow(String domainCode, String propertyName) {
        Domain ambientDomain = domainContextProvider.getCurrentDomainSafely();
        domainContextProvider.clearCurrentDomain();
        try {
            return harmonyStoredPropertyDao.find(domainCode, propertyName);
        } finally {
            if (ambientDomain != null) {
                domainContextProvider.setCurrentDomain(ambientDomain);
            }
        }
    }

    private HarmonyStoredPropertySource storeSnapshot() {
        return (HarmonyStoredPropertySource) environment.getPropertySources()
                .get(HarmonyStoredPropertySource.NAME);
    }

    private void clearPropertyCache() {
        cacheManager.getCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE).clear();
    }
}
