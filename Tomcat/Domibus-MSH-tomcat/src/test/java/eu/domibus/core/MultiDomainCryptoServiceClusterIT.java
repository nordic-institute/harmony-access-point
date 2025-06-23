package eu.domibus.core;

import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.pki.CertificateEntry;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Paths;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Calendar;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_LOCATION;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;

/**
 * @author François Gautier
 * @since 5.2
 */
public class MultiDomainCryptoServiceClusterIT extends MultiDomainCryptoServiceBase {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MultiDomainCryptoServiceClusterIT.class);
    protected static final String TRUSTSTORE_3_CERTIFICATES = "gateway_truststore_3_certs.jks";

    @BeforeEach
    public void initializeTest() {
        setClusteredProperty(true);
    }

    @AfterEach
    public void shutdown() {
        setClusteredProperty(false);
    }

    @Test
    public void changedFileAndAddedCertificate() throws IOException {
        
        String added_cer = "new_cer_gw";

        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, initialStoreEntries.size());
        Assertions.assertFalse(initialStoreEntries.stream().anyMatch(entry -> entry.getName().equals(added_cer)));
        Assertions.assertFalse(initialStoreEntries.stream().anyMatch(entry -> entry.getName().equals("green_gw")));
        checkDiskFileinSyncWithMemoryStore();

        // change trust file to simulate a cluster propagation
        final String newTruststorePath = cloneTruststoreTemplate(domibusConfigurationService.getConfigLocation());
        domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, newTruststorePath);

        // file changed but the trust in memory not
        List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, trustStoreEntries.size());
        Assertions.assertFalse(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals("green_gw")));
        checkDiskFileinSyncWithMemoryStore(false);

        // when adding or removing a cert, the store is read from the disk first to have the latest version
        final X509Certificate x509Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(10L),
                "CN=red_gw,OU=Domibus,O=eDelivery,C=EU",
                DateUtils.addDays(Calendar.getInstance().getTime(), -1),
                DateUtils.addDays(Calendar.getInstance().getTime(), 100));
        multiDomainCryptoService.addCertificate(domainContextProvider.getCurrentDomain(), Arrays.asList(new CertificateEntry(added_cer, x509Certificate)), true);

        trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(4, trustStoreEntries.size());
        Assertions.assertTrue(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals(added_cer)));
        Assertions.assertTrue(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals("green_gw")));
        checkDiskFileinSyncWithMemoryStore();
    }

    @Test
    public void changedFileAndAddedAndRemovedCertificate() throws IOException {

        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        String removed_cer = "red_gw";

        List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, initialStoreEntries.size());
        Assertions.assertTrue(initialStoreEntries.stream().anyMatch(entry -> entry.getName().equals("blue_gw")));
        Assertions.assertTrue(initialStoreEntries.stream().anyMatch(entry -> entry.getName().equals(removed_cer)));
        checkDiskFileinSyncWithMemoryStore();

        // change trust file to simulate a cluster propagation; new trust has the green_gw cert also
        final String newTruststorePath = cloneTruststoreTemplate(domibusConfigurationService.getConfigLocation());
        domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, newTruststorePath);

        // file changed but the trust in memory not
        List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, trustStoreEntries.size());
        Assertions.assertFalse(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals("green_gw")));
        checkDiskFileinSyncWithMemoryStore(false);

        // when adding or removing a cert, the store is read from the disk first to have the latest version
        multiDomainCryptoService.removeCertificate(domainContextProvider.getCurrentDomain(), removed_cer);

        trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, trustStoreEntries.size());
        Assertions.assertTrue(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals("blue_gw")));
        Assertions.assertFalse(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals(removed_cer)));
        checkDiskFileinSyncWithMemoryStore();
    }

    @Test
    public void multipleChangesToTrustStore() {
        
        String added_cer = "new_cer_gw";

        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, initialStoreEntries.size());
        Assertions.assertFalse(initialStoreEntries.stream().anyMatch(entry -> entry.getName().equals(added_cer)));
        checkDiskFileinSyncWithMemoryStore();

        List<String> addedCertNames = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            addedCertNames.add("new_cert" + i);
        }
        List<Runnable> tasks = new ArrayList<>();
        for (String name : addedCertNames) {
            tasks.add(() -> addNewCertificate(name));
        }
        runThreads(tasks);

        List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(12, trustStoreEntries.size());
        for (String name : addedCertNames) {
            Assertions.assertTrue(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals(name)));
        }
        checkDiskFileinSyncWithMemoryStore();

        tasks = new ArrayList<>();
        for (String name : addedCertNames) {
            tasks.add(() -> removeCertificate(name));
        }
        runThreads(tasks);

        trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, trustStoreEntries.size());
        for (String name : addedCertNames) {
            Assertions.assertFalse(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals(name)));
        }
        checkDiskFileinSyncWithMemoryStore();
    }

    @Test
    public void changedFileAndAddedSameCertificate() throws IOException {

        String added_cer = "green_gw";

        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, initialStoreEntries.size());
        Assertions.assertFalse(initialStoreEntries.stream().anyMatch(entry -> entry.getName().equals(added_cer)));
        Assertions.assertFalse(initialStoreEntries.stream().anyMatch(entry -> entry.getName().equals("green_gw")));
        checkDiskFileinSyncWithMemoryStore();

        // change trust file to simulate a cluster propagation
        final String newTruststorePath = cloneTruststoreTemplate(domibusConfigurationService.getConfigLocation());
        domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, newTruststorePath);

        // file changed but the trust in memory not
        List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, trustStoreEntries.size());
        Assertions.assertFalse(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals("green_gw")));
        checkDiskFileinSyncWithMemoryStore(false);

        // when adding or removing a cert, the store is read from the disk first to have the latest version
        String fileName = "red_gw.cer";
        byte[] content = getKeystoreContentForDomainFromClasspath(fileName, domain);
        X509Certificate x509Certificate = certificateService.loadCertificate(Base64.getEncoder().encodeToString(content));
        boolean added = multiDomainCryptoService.addCertificate(domainContextProvider.getCurrentDomain(), x509Certificate, added_cer, true);
        Assertions.assertFalse(added);
        trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(3, trustStoreEntries.size());
        Assertions.assertTrue(trustStoreEntries.stream().anyMatch(entry -> entry.getName().equals("green_gw")));
        checkDiskFileinSyncWithMemoryStore();
    }

    private String cloneTruststoreTemplate(String basePath) {
        char[] password = "test123".toCharArray();

        String originalFile = Paths.get(basePath, KEYSTORES, TRUSTSTORE_3_CERTIFICATES).toAbsolutePath().toString();
        String newFile = Paths.get(basePath, KEYSTORES, "tmp_" + System.nanoTime() + "_" + TRUSTSTORE_3_CERTIFICATES).toAbsolutePath().toString();
        try {
            FileUtils.copyFile(new File(originalFile), new File(newFile));
            assertThat("The original truststore doesn't contain the expected aliases", pkiUtil.getAliasesFromKeyStoreFile(originalFile, password), containsInAnyOrder("blue_gw", "red_gw", "green_gw"));
            assertThat("The truststore was probably corrupted by previous test", pkiUtil.getAliasesFromKeyStoreFile(newFile, password), containsInAnyOrder("blue_gw", "red_gw", "green_gw"));
        } catch (KeyStoreException | IOException | CertificateException | NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
        return newFile;
    }
}
