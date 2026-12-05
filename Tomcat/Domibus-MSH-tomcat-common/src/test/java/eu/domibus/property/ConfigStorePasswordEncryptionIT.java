package eu.domibus.property;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.core.property.encryption.PasswordEncryptionContextFactory;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.store.HarmonyStoredPropertyDao;
import eu.domibus.core.property.store.HarmonyStoredPropertyEntity;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.ConfigurableEnvironment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MAIL_SMTP_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_UI_TITLE_NAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ConfigStorePasswordEncryptionIT extends AbstractTomcatTestIT {

    private static final String DEFAULT_DOMAIN_CODE = "default";
    private static final String CLEARTEXT = "s3cret-mail-password";

    @Autowired
    HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    @Autowired
    HarmonyPropertyStore harmonyPropertyStore;

    @Autowired
    HarmonyEncryptionKeyFile harmonyEncryptionKeyFile;

    @Autowired
    PasswordEncryptionContextFactory passwordEncryptionContextFactory;

    @Autowired
    ConfigurableEnvironment environment;

    @Autowired
    CacheManager cacheManager;

    Domain defaultDomain = new Domain(DEFAULT_DOMAIN_CODE, "Default");

    @BeforeEach
    public void prepare() {
        harmonyEncryptionKeyFile.provisionAtConfiguredLocation();
        domainContextProvider.setCurrentDomain(defaultDomain);
        clearPropertyCache();
    }

    @AfterEach
    public void cleanUp() {
        // the store's rows live on the general schema: the deletes go through the store so they
        // target the right copy regardless of the ambient domain
        harmonyPropertyStore.deleteRow(defaultDomain, DOMIBUS_MAIL_SMTP_PASSWORD);
        harmonyPropertyStore.deleteRow(defaultDomain, DOMIBUS_UI_TITLE_NAME);
        // the deletes bypass the write funnel, so the in-memory store snapshot must be re-read or
        // it keeps serving the deleted values to every later test of the context
        harmonyPropertyStore.refreshSnapshot();
        clearPropertyCache();
    }

    /**
     * Reads the row with the ambient domain cleared, the way the store does, so the general-schema
     * table is read and not a domain schema's. The scope is named by the caller because a row keys
     * by what the property governs: a deployment-wide property under the global sentinel, a domain
     * property under its domain code.
     */
    private Optional<HarmonyStoredPropertyEntity> storeRow(String domainCode, String propertyName) {
        domainContextProvider.clearCurrentDomain();
        try {
            return harmonyStoredPropertyDao.find(domainCode, propertyName);
        } finally {
            domainContextProvider.setCurrentDomain(defaultDomain);
        }
    }

    @Test
    public void encryptedPropertyPersistsAsAnEncRowAndReadsBackDecrypted() {
        domibusPropertyProvider.setProperty(DOMIBUS_MAIL_SMTP_PASSWORD, CLEARTEXT);

        HarmonyStoredPropertyEntity row = storeRow(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_MAIL_SMTP_PASSWORD)
                .orElseThrow(() -> new AssertionError("the store row was not written"));
        assertTrue(row.getPropertyValue().startsWith("ENC("), "the row must hold the ENC(...) form");
        assertFalse(row.getPropertyValue().contains(CLEARTEXT), "no cleartext may rest in the store");

        // the freshly set value reads back through the store snapshot the write refreshed
        assertEquals(CLEARTEXT, domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_PASSWORD));

        // a restarted node resolves the persisted ENC(...) row from the ladder: reload the snapshot
        // from the database and assert the provider decrypts it with the materialized key
        harmonyPropertyStore.refreshSnapshot();
        clearPropertyCache();
        assertEquals(CLEARTEXT, domibusPropertyProvider.getProperty(DOMIBUS_MAIL_SMTP_PASSWORD));
    }

    @Test
    public void nonEncryptedPropertyPersistsVerbatim() {
        domibusPropertyProvider.setProperty(defaultDomain, DOMIBUS_UI_TITLE_NAME, "Harmony Round Trip");

        HarmonyStoredPropertyEntity row = storeRow(DEFAULT_DOMAIN_CODE, DOMIBUS_UI_TITLE_NAME)
                .orElseThrow(() -> new AssertionError("the store row was not written"));
        assertEquals("Harmony Round Trip", row.getPropertyValue());
    }

    @Test
    public void missingKeyWithEncryptedRowsRefusesInsteadOfRegenerating() throws IOException {
        // an encrypted row exists but the key file is gone: a silent regeneration would leave the
        // row undecryptable forever, so the gate must refuse with the restore remediation
        harmonyPropertyStore.saveRow(defaultDomain, DOMIBUS_MAIL_SMTP_PASSWORD, "ENC(bm90LXJlYWw=)");
        Path keyFile = configuredKeyFile();
        Path parked = keyFile.resolveSibling(keyFile.getFileName() + ".parked");
        Files.move(keyFile, parked);
        try {
            DomibusCoreException refusal = assertThrows(DomibusCoreException.class,
                    () -> harmonyEncryptionKeyFile.provisionAtConfiguredLocation());
            assertTrue(refusal.getMessage().contains("Restore the key file"));
        } finally {
            Files.move(parked, keyFile);
        }
    }

    private Path configuredKeyFile() {
        return Paths.get(passwordEncryptionContextFactory
                .getPasswordEncryptionContext(null).getEncryptedKeyLocation());
    }

    private void clearPropertyCache() {
        cacheManager.getCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE).clear();
    }
}
