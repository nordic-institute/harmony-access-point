package eu.domibus.core;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.crypto.SameResourceCryptoException;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.crypto.TLSMshCertificateManagerImpl;
import eu.domibus.core.crypto.TruststoreDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.platform.commons.util.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static eu.domibus.api.multitenancy.DomainService.DEFAULT_DOMAIN;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.crypto.TLSMshCertificateManagerImpl.TLS_MSH_TRUSTSTORE_NAME;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
public class TLSMshCertificateManagerIT extends AbstractTomcatTestIT {
    public static final String KEYSTORES = "keystores";

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSMshCertificateManagerIT.class);

    @Autowired
    private TLSMshCertificateManagerImpl tlsMshCertificateManager;

    @Autowired
    TruststoreDao truststoreDao;

    @Autowired
    DomibusConfigurationService domibusConfigurationService;

    @Autowired
    CertificateHelper certificateHelper;

    @Autowired
    PlatformTransactionManager transactionManager;

    @BeforeEach
    public void clean() throws IOException {
        resetCacheInitialTruststore();
    }

    /**
     * Removes a truststore row left by a case whose migration did not consume it.
     * Teardown runs after a failed case too.
     */
    @AfterEach
    public void removeAnyStoredTruststore() {
        truststoreDao.deleteByName(TLS_MSH_TRUSTSTORE_NAME);
    }

    @Autowired
    DomibusTaskExecutor domainTaskExecutor;

    /**
     * The TLS manager is the second route that migrates a legacy row onto disk, and it reaches the
     * same reconciliation. This case therefore adopts into a destination of its own that starts
     * absent, the only state that authorises adoption: a destination holding different bytes is an
     * authority conflict, never a replacement.
     * <p>
     * The absence is arranged by naming a file this case owns, never by deleting the shared store
     * and never by moving a date.
     */
    @Test
    public void persistTrustStoresIfApplicable() throws IOException {
        final String initialTruststoreLocation = domibusPropertyProvider.getProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION);
        final String adoptedRelative = KEYSTORES + "/tls_msh_adopted_destination.jks";
        final Path adopted = Paths.get(domibusConfigurationService.getConfigLocation(), adoptedRelative);

        try {
            List<TrustStoreEntry> storeEntries = tlsMshCertificateManager.getTrustStoreEntries();
            Assertions.assertEquals(2, storeEntries.size());

            byte[] legacyContent = getResourceFromClasspath("keystores/gateway_truststore2.jks");
            domainTaskExecutor.submit(() -> createStore(TLS_MSH_TRUSTSTORE_NAME, "keystores/gateway_truststore2.jks"), DEFAULT_DOMAIN);

            Assertions.assertTrue(storedInTheDatabase(TLS_MSH_TRUSTSTORE_NAME));

            Files.deleteIfExists(adopted);
            domibusPropertyProvider.setProperty(DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION, adoptedRelative);
            Assertions.assertFalse(Files.exists(adopted));

            tlsMshCertificateManager.saveStoresFromDBToDisk();

            Assertions.assertFalse(storedInTheDatabase(TLS_MSH_TRUSTSTORE_NAME));
            Assertions.assertTrue(Files.exists(adopted), "the legacy row should have been published at the absent destination");
            Assertions.assertArrayEquals(legacyContent, Files.readAllBytes(adopted));

            storeEntries = tlsMshCertificateManager.getTrustStoreEntries();
            Assertions.assertEquals(9, storeEntries.size());
            Assertions.assertTrue(storeEntries.stream().anyMatch(entry -> entry.getName().equals("cefsupportgw")));
        } finally {
            if (StringUtils.isNotBlank(initialTruststoreLocation)) {
                domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION, initialTruststoreLocation);
            }
            Files.deleteIfExists(adopted);
        }
    }

    @Test
    public void getTrustStoreEntries() {
        List<TrustStoreEntry> trustStoreEntries = tlsMshCertificateManager.getTrustStoreEntries();
        Assertions.assertEquals(2, trustStoreEntries.size());
    }

    @Test
    public void addCertificate() throws IOException {
        List<TrustStoreEntry> trustStoreEntries = tlsMshCertificateManager.getTrustStoreEntries();
        Assertions.assertEquals(2, trustStoreEntries.size());

        Path path = Paths.get(domibusConfigurationService.getConfigLocation(), KEYSTORES, "green_gw.cer");
        byte[] content = Files.readAllBytes(path);
        String green_gw = "green_gw";
        tlsMshCertificateManager.addCertificate(content, green_gw);

        trustStoreEntries = tlsMshCertificateManager.getTrustStoreEntries();
        Assertions.assertEquals(3, trustStoreEntries.size());
        Assertions.assertTrue(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals(green_gw)));
    }

    @Test
    public void removeCertificate() {
        List<TrustStoreEntry> trustStoreEntries = tlsMshCertificateManager.getTrustStoreEntries();
        Assertions.assertEquals(2, trustStoreEntries.size());

        String blue_gw = "blue_gw";
        tlsMshCertificateManager.removeCertificate(blue_gw);

        trustStoreEntries = tlsMshCertificateManager.getTrustStoreEntries();
        Assertions.assertEquals(1, trustStoreEntries.size());
        Assertions.assertFalse(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals(blue_gw)));
    }

    @Test
    public void replaceTrustStore() throws IOException {
        List<TrustStoreEntry> trustStoreEntries = tlsMshCertificateManager.getTrustStoreEntries();
        Assertions.assertEquals(2, trustStoreEntries.size());

        String relativePath = KEYSTORES + "/cefsupportgwtruststore.jks";
        Path path = Paths.get(domibusConfigurationService.getConfigLocation(), relativePath);

        byte[] content = Files.readAllBytes(path);
        String fileName = relativePath;
        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(TLS_MSH_TRUSTSTORE_NAME, fileName, content, "test123");

        tlsMshCertificateManager.replaceTrustStore(storeInfo);

        trustStoreEntries = tlsMshCertificateManager.getTrustStoreEntries();
        Assertions.assertEquals(9, trustStoreEntries.size());
    }

    /** Tolerates only the answer that nothing needed restoring, every other failure escapes. */
    private void resetCacheInitialTruststore() throws IOException {
        String storePassword = "test123";
        String relativePath = KEYSTORES + "/gateway_truststore_original.jks";

        Path path = Paths.get(domibusConfigurationService.getConfigLocation(), relativePath);
        byte[] content = Files.readAllBytes(path);

        domibusPropertyProvider.setProperty(DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION, KEYSTORES + "/mykeystore.jks");
        domibusPropertyProvider.setProperty(DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_TYPE, "jks");
        domibusPropertyProvider.setProperty(DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, "test123");

        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(TLS_MSH_TRUSTSTORE_NAME, KEYSTORES + "/mykeystore.jks", content, storePassword);
        try {
            tlsMshCertificateManager.replaceTrustStore(storeInfo);
        } catch (SameResourceCryptoException alreadyHoldsIt) {
            LOG.info(alreadyHoldsIt.getMessage());
        }
    }

    /**
     * The class holds no transaction, and this read needs one. It takes its own, so it sees what
     * is committed and holds nothing open across the arbitrated operations around it.
     */
    private boolean storedInTheDatabase(String storeName) {
        return Boolean.TRUE.equals(new TransactionTemplate(transactionManager)
                .execute(status -> truststoreDao.existsWithName(storeName)));
    }
}
