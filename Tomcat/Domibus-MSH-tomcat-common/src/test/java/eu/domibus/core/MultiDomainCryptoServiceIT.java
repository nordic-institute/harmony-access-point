package eu.domibus.core;

import eu.domibus.api.cluster.Command;
import eu.domibus.api.cluster.CommandProperty;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.pki.CertificateEntry;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.core.clustering.ControllerListenerService;
import eu.domibus.core.crypto.TruststoreEntity;
import eu.domibus.core.crypto.spi.CryptoSpiException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.collections.EnumerationUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import eu.domibus.test.common.PKIUtil;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.commons.lang3.tuple.Pair;
import eu.domibus.core.certificate.HarmonyStoreMutationCoordinator;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_TRUSTSTORE_NAME;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * @author Ion Perpegel
 * @since 5.0
 */

public class MultiDomainCryptoServiceIT extends MultiDomainCryptoServiceBase {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MultiDomainCryptoServiceIT.class);

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    HarmonyStoreMutationCoordinator storeMutationCoordinator;

    @Autowired
    ControllerListenerService controllerListenerService;

    /** Flushes the migration's own unit, so an independent read meets a real uncommitted delete. */
    @PersistenceContext
    EntityManager entityManager;

    @BeforeEach
    public void initializeTest() {
        setClusteredProperty(false);
    }

    /**
     * The migration adopts a legacy row only where nothing is there to lose. The case therefore
     * arranges a genuinely absent destination of its own before adopting, rather than letting the
     * adoption land on the fixture store: under the reconciliation contract a destination holding
     * different bytes is a conflict, so the adoption needs a destination that starts absent.
     * <p>
     * The absent destination is a file this case owns and creates by not creating it, so nothing
     * outside the fixture is touched, and the location goes back in the finally.
     */
    @Test
    public void saveStoresFromDBToDisk() throws IOException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String initialLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Path adopted = getPath("saveStoresFromDBToDisk_adopted.jks");

        try {
            //delete any leftovers from other tests
            truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
            Assertions.assertFalse(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME));

            createStore(DOMIBUS_TRUSTSTORE_NAME, "keystores/gateway_truststore2.jks");

            boolean exists = truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME);
            Assertions.assertTrue(exists);

            byte[] legacyContent = getResourceFromClasspath("keystores/gateway_truststore2.jks");

            // the destination is genuinely absent, which is the only state that authorises adoption
            Files.deleteIfExists(adopted);
            relocateTruststore(adopted.toString(), "test123");
            Assertions.assertFalse(Files.exists(adopted));

            multiDomainCryptoService.saveStoresFromDBToDisk();

            exists = truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME);
            Assertions.assertFalse(exists);

            // what landed is the row's material, checked against the bytes that fed the row rather
            // than against an entry count read from somewhere else
            Assertions.assertTrue(Files.exists(adopted), "the legacy row should have been published at the absent destination");
            Assertions.assertArrayEquals(legacyContent, Files.readAllBytes(adopted));

            // the in-memory store is still the previous one: this observation is about what the
            // service currently holds, and it is not evidence that the adoption happened
            List<TrustStoreEntry> storeEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(2, storeEntries.size());
            Assertions.assertTrue(storeEntries.stream().noneMatch(entry -> entry.getName().equals("cefsupportgw")));

            // the reload happens while the adopted destination is still the configured one, which
            // is what demonstrates that published material can become the store the service uses
            multiDomainCryptoService.resetTrustStore(domain);

            storeEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(9, storeEntries.size());
            Assertions.assertTrue(storeEntries.stream().anyMatch(entry -> entry.getName().equals("cefsupportgw")));
        } finally {
            // configuration, credential and loaded state go back here, in this order, before the
            // case's own files are removed. Leaving the loaded state to the next @BeforeEach would
            // hand the following case a store this one adopted.
            relocateTruststore(initialLocation, "test123");
            setTruststorePassword(initialPassword);
            multiDomainCryptoService.resetTrustStore(domain);
            Files.deleteIfExists(adopted);
            Files.deleteIfExists(Paths.get(adopted + ".password"));
        }
    }

    @Test
    public void replaceTrustStore() throws IOException {
        String newStoreName = "gateway_truststore2.jks";
        String storePassword = "test123";


//        Path path = getPath(newStoreName);
        byte[] content = getKeystoreContentForDomainFromClasspath(newStoreName, domain);
        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(DOMIBUS_TRUSTSTORE_NAME, newStoreName, content, storePassword);

        KeyStore initialStore = multiDomainCryptoService.getTrustStore(domain);
        KeyStoreContentInfo initialStoreContent = multiDomainCryptoService.getTrustStoreContent(domain);
        List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);

        multiDomainCryptoService.replaceTrustStore(domain, storeInfo);

        KeyStore newStore = multiDomainCryptoService.getTrustStore(domain);
        List<TrustStoreEntry> newStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        KeyStoreContentInfo newStoreContent = multiDomainCryptoService.getTrustStoreContent(domain);

        Assertions.assertNotEquals(initialStore, newStore);
        Assertions.assertNotEquals(initialStoreContent.getContent(), newStoreContent.getContent());
        Assertions.assertNotEquals(initialStoreEntries.size(), newStoreEntries.size());
    }

    @Test
    public void replaceTrustStoreWithDifferentTypeAndPassword() throws IOException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        try {
            setTruststorePassword("test123");

            Domain domain = DomainService.DEFAULT_DOMAIN;
            String initialLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
            String initialType = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_TYPE);

            String newStoreName = "gateway_truststore_diffPass.p12";
            String newStorePassword = "test1234";

//            Path path = getPath(newStoreName);
            byte[] content = getResourceFromClasspath("keystores/" + newStoreName);//  Files.readAllBytes(path);
            KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(DOMIBUS_TRUSTSTORE_NAME, newStoreName, content, newStorePassword);

            KeyStore initialStore = multiDomainCryptoService.getTrustStore(domain);
            KeyStoreContentInfo initialStoreContent = multiDomainCryptoService.getTrustStoreContent(domain);
            List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);

            multiDomainCryptoService.replaceTrustStore(domain, storeInfo);

            String newLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
            String newType = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_TYPE);
            String newPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

            // initial properties didn't change
            Assertions.assertEquals(initialLocation, newLocation);
            Assertions.assertEquals(initialType, newType);
            Assertions.assertEquals(initialPassword, newPassword);

            // can still open the store
            KeyStore newStore = multiDomainCryptoService.getTrustStore(domain);
            List<TrustStoreEntry> newStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            KeyStoreContentInfo newStoreContent = multiDomainCryptoService.getTrustStoreContent(domain);

            Assertions.assertNotEquals(initialStore, newStore);
            Assertions.assertNotEquals(initialStoreContent.getContent(), newStoreContent.getContent());
            Assertions.assertNotEquals(initialStoreEntries.size(), newStoreEntries.size());

        } finally {
            setTruststorePassword(initialPassword);
        }
    }

    @Test
    public void replaceTrustStoreWithDifferentTypeAndPasswordWhenCurrentStoreIsBroken() throws IOException {
        Domain domain = DomainService.DEFAULT_DOMAIN;
        String initialLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        String initialType = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_TYPE);
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        //change the password domibus property to incur error when trying to get it
        setTruststorePassword("test111");
        String modifiedInitialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        String newStoreName = "gateway_truststore_diffPass.p12";
        String newStorePassword = "test1234";

        Path path = Paths.get(domibusConfigurationService.getConfigLocation(), KEYSTORES, newStoreName);
        byte[] content = Files.readAllBytes(path);
        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(DOMIBUS_TRUSTSTORE_NAME, newStoreName, content, newStorePassword);

        // error trying to check that the store is changed on disk and reload since the password is not correct
        Assertions.assertThrows(CryptoException.class, () -> multiDomainCryptoService.isTrustStoreChangedOnDisk(domain));
        Assertions.assertThrows(CryptoSpiException.class, () -> multiDomainCryptoService.resetTrustStore(domain));

        // still can replace it
        multiDomainCryptoService.replaceTrustStore(domain, storeInfo);

        String newLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        String newType = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_TYPE);
        String newPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        // initial properties didn't change
        Assertions.assertEquals(initialLocation, newLocation);
        Assertions.assertEquals(initialType, newType);
        Assertions.assertEquals(modifiedInitialPassword, newPassword);

        // can still open the store
        List<TrustStoreEntry> newStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);

        Assertions.assertEquals(1, newStoreEntries.size());
    }

    @Test
    public void getTrustStoreEntries() {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        try {
            setTruststorePassword("test123");
            List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(DomainService.DEFAULT_DOMAIN);

            KeystorePersistenceInfo trustPersistInfo = keystorePersistenceService.getTrustStorePersistenceInfo();
            List<TrustStoreEntry> trustStoreEntries2 = certificateService.getStoreEntries(trustPersistInfo);

            Assertions.assertEquals(trustStoreEntries2.size(), trustStoreEntries.size());
            Assertions.assertEquals(trustStoreEntries2.get(0), trustStoreEntries.get(0));

            Assertions.assertEquals(2, trustStoreEntries.size());
        } finally {
            setTruststorePassword(initialPassword);
        }
    }

    @Test
    public void addCertificate() throws IOException {
        List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        Assertions.assertEquals(2, initialStoreEntries.size());

        String certName = "green_gw.cer";
        byte[] content = getKeystoreContentForDomainFromClasspath(certName, domain);
        String green_gw = "green_gw";
        X509Certificate x509Certificate = certificateService.loadCertificate(Base64.getEncoder().encodeToString(content));
        multiDomainCryptoService.addCertificate(domainContextProvider.getCurrentDomain(), Arrays.asList(new CertificateEntry(green_gw, x509Certificate)), true);

        List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
        assertNotNull(trustStoreEntries);
        List<String> trustStoreEntryNames = trustStoreEntries.stream().map(TrustStoreEntry::getName).collect(Collectors.toList());
        assertThat("Truststore entry size is not as expected: " + trustStoreEntryNames, trustStoreEntryNames, hasSize(3));
        assertThat("Truststore doesn't contain the expected alias: " + trustStoreEntryNames, trustStoreEntryNames, hasItem(green_gw));
    }

    @Test
    public void addCertificatesWithSameIssuerSN() throws Exception {
        PKIUtil pkiUtil = new PKIUtil();
        KeyPair keyPair1 = PKIUtil.generateKeyPair();
        KeyPair keyPair2 = PKIUtil.generateKeyPair();
        Date notBefore = DateUtils.addDays(Calendar.getInstance().getTime(), -30);
        Date notAfter = DateUtils.addDays(Calendar.getInstance().getTime(), 30);
        final X509Certificate newCert1 = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(1),
                "C=BE,O=eDelivery,CN=new_certif", notBefore, notAfter, keyPair1);
        final X509Certificate newCert2 = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(1),
                "C=BE,O=eDelivery,CN=new_certif", notBefore, notAfter, keyPair2);

        multiDomainCryptoService.addCertificate(domain, Arrays.asList(new CertificateEntry("new_cert1", newCert1)), true);
        Throwable exception = Assertions.assertThrows(Exception.class,
                () -> multiDomainCryptoService.addCertificate(domain, Arrays.asList(new CertificateEntry("new_cert2", newCert2)), true)
        );
        assertThat(exception.getMessage(), containsString("Duplicate Issuer and Serial Number found"));
    }

    @Test
    public void addSameCertificateTwiceWithDiffAlias() throws Exception {
        PKIUtil pkiUtil = new PKIUtil();
        KeyPair keyPair1 = PKIUtil.generateKeyPair();
        Date notBefore = DateUtils.addDays(Calendar.getInstance().getTime(), -30);
        Date notAfter = DateUtils.addDays(Calendar.getInstance().getTime(), 30);
        final X509Certificate newCert1 = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(1),
                "C=BE,O=eDelivery,CN=new_certif", notBefore, notAfter, keyPair1);

        multiDomainCryptoService.addCertificate(domain, Arrays.asList(new CertificateEntry("new_cert3", newCert1)), true);
        multiDomainCryptoService.addCertificate(domain, Arrays.asList(new CertificateEntry("new_cert4", newCert1)), true);
    }

    @Test
    public void getCertificateFromTruststore() throws KeyStoreException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        try {
            setTruststorePassword("test123");

            List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);

            Assertions.assertEquals(2, initialStoreEntries.size());

            String blue_gw = "blue_gw";
            X509Certificate certificateFromTruststore = multiDomainCryptoService.getCertificateFromTruststore(domain, blue_gw);

            Assertions.assertTrue(certificateFromTruststore.getIssuerDN().getName().contains(blue_gw));

        } finally {
            setTruststorePassword(initialPassword);
        }
    }

    @Test
    public void getTrustStoreReplaceTrustStore() throws KeyStoreException, IOException {
        String fileName = "cefsupportgwtruststore.jks";

        KeyStore trustStore = multiDomainCryptoService.getTrustStore(domain);
        Assertions.assertTrue(trustStore.containsAlias("blue_gw"));

//        Path path = getPath(file_name);
        byte[] content = getKeystoreContentForDomainFromClasspath(fileName, domain);

        String password = "test123";
        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(DOMIBUS_TRUSTSTORE_NAME, fileName, content, password);

        multiDomainCryptoService.replaceTrustStore(DomainService.DEFAULT_DOMAIN, storeInfo);

        trustStore = multiDomainCryptoService.getTrustStore(domain);
        Assertions.assertTrue(trustStore.containsAlias("ceftestparty4gw"));
    }

    @Test
    public void isCertificateChainValid() {
        String blue_gw = "blue_gw";

        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        try {
            setTruststorePassword("test123");
            boolean certificateChainValid = multiDomainCryptoService.isCertificateChainValid(domainContextProvider.getCurrentDomain(), blue_gw);
            Assertions.assertTrue(certificateChainValid);
        } finally {
            setTruststorePassword(initialPassword);
        }
    }

    @Test
    public void removeCertificate() {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        try {
            setTruststorePassword("test123");

            List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(2, trustStoreEntries.size());

            String red_gw = "red_gw";
            boolean removed = multiDomainCryptoService.removeCertificate(domainContextProvider.getCurrentDomain(), red_gw);

            Assertions.assertTrue(removed);
            trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(1, trustStoreEntries.size());
            Assertions.assertTrue(trustStoreEntries.stream().noneMatch(entry -> entry.getName().equals(red_gw)));
        } finally {
            setTruststorePassword(initialPassword);
        }
    }

    @Test
    public void removeSameCertificate() {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        try {
            setTruststorePassword("test123");

            List<TrustStoreEntry> trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(2, trustStoreEntries.size());

            String red_gw = "red_gw";
            boolean removed = multiDomainCryptoService.removeCertificate(domainContextProvider.getCurrentDomain(), red_gw);

            Assertions.assertTrue(removed);
            trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(1, trustStoreEntries.size());
            Assertions.assertTrue(trustStoreEntries.stream().noneMatch(entry -> entry.getName().equals(red_gw)));

            removed = multiDomainCryptoService.removeCertificate(domainContextProvider.getCurrentDomain(), red_gw);

            Assertions.assertFalse(removed);
            trustStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(1, trustStoreEntries.size());
            Assertions.assertTrue(trustStoreEntries.stream().noneMatch(entry -> entry.getName().equals(red_gw)));

        } finally {
            setTruststorePassword(initialPassword);
        }
    }

    @Test
    public void isChangedOnDisk() throws KeyStoreException, IOException, CertificateException, NoSuchAlgorithmException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String newCertificateAlias = "tmp_cert";
        char[] password = "test123".toCharArray();
        try {
            setTruststorePassword("test123");

            KeyStore trustStore = multiDomainCryptoService.getTrustStore(domain);
            Assertions.assertTrue(trustStore.containsAlias("blue_gw"));

            List<TrustStoreEntry> initialStoreEntries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertEquals(2, initialStoreEntries.size());

            String truststorePath = domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
            addCertificateAndPersist(newCertificateAlias, password, truststorePath);

            boolean isChangedOnDisk = multiDomainCryptoService.isTrustStoreChangedOnDisk(domain);
            Assertions.assertTrue(isChangedOnDisk, "The keyStore on disk should have changed. Found: "
                    +  EnumerationUtils.toList(multiDomainCryptoService.getTrustStore(domain).aliases()));

            trustStore = multiDomainCryptoService.getTrustStore(domain);
            Assertions.assertFalse(trustStore.containsAlias(newCertificateAlias));

            multiDomainCryptoService.resetTrustStore(domain);
            trustStore = multiDomainCryptoService.getTrustStore(domain);
            Assertions.assertTrue(trustStore.containsAlias(newCertificateAlias));
        } finally {
            setTruststorePassword(initialPassword);
            String truststorePath = domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
            deleteCertificateAndPersist(newCertificateAlias, password, truststorePath);
        }
    }

    private void deleteCertificateAndPersist(String newCertificateAlias, char[] password, String truststorePath) throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException {
        KeyStore keyStore = pkiUtil.loadKeyStore(truststorePath, password);
        try (FileInputStream fis = new FileInputStream(truststorePath)) {
            keyStore.load(fis, password);
        }
        keyStore.deleteEntry(newCertificateAlias);
        try (FileOutputStream fos = new FileOutputStream(truststorePath)) {
            keyStore.store(fos, password);
        }
    }

    private void addCertificateAndPersist(String newCertificateAlias, char[] password, String truststorePath) throws IOException, KeyStoreException, CertificateException, NoSuchAlgorithmException {
        KeyStore keyStore = pkiUtil.loadKeyStore(truststorePath, password);
        final X509Certificate x509Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(10L),
                "CN=red_gw,OU=Domibus,O=eDelivery,C=EU",
                DateUtils.addDays(Calendar.getInstance().getTime(), -1),
                DateUtils.addDays(Calendar.getInstance().getTime(), 100));
        keyStore.setCertificateEntry(newCertificateAlias, x509Certificate);
        try (FileOutputStream fos = new FileOutputStream(truststorePath)) {
            keyStore.store(fos, password);
        }
    }

    /**
     * A reload a cluster peer signals arrives through the cluster listener, which runs every command
     * inside a transaction of its own, and it must replace this node's memory from the shared file
     * under that transaction. A reload operation left on the coordinator's strict entry is refused
     * there, and the node keeps serving a stale store until it restarts.
     *
     * <p>The deployment is clustered for the case, so the arbitration takes the lock row as a
     * deployed cluster does, and the command names an origin no node carries, so this node runs it
     * as a peer's command rather than skipping it as its own.
     */
    @Test
    public void reloadTruststoreCommand_fromAPeerReplacesTheMemoryStoreInsideTheListenersTransaction() throws Exception {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String initialClustered = domibusPropertyProvider.getProperty(DOMIBUS_DEPLOYMENT_CLUSTERED);
        String truststorePath = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Domain previousDomain = domainContextProvider.getCurrentDomainSafely();
        String alias = "peer_reload_gw";
        char[] password = "test123".toCharArray();
        try {
            setGlobalProperty(DOMIBUS_DEPLOYMENT_CLUSTERED, "true");
            domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
            setTruststorePassword("test123");
            addCertificateAndPersist(alias, password, truststorePath);
            Assertions.assertFalse(multiDomainCryptoService.getTrustStore(domain).containsAlias(alias),
                    "the shared file changed and this node's memory did not, which is what a peer meets");

            try {
                controllerListenerService.onMessage(itTestsService.getActiveMQTextMessage(
                        Pair.of(Command.COMMAND, Command.RELOAD_TRUSTSTORE),
                        Pair.of(MessageConstants.DOMAIN, DomainService.DEFAULT_DOMAIN.getCode()),
                        Pair.of(CommandProperty.ORIGIN_SERVER, "a-peer-of-this-node")));
            } finally {
                // The listener clears every custom logging key on its way out, the current domain among them.
                domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
            }

            Assertions.assertTrue(multiDomainCryptoService.getTrustStore(domain).containsAlias(alias),
                    "the peer's reload must replace this node's memory from the shared file");
            checkDiskFileinSyncWithMemoryStore();
        } finally {
            setTruststorePassword(initialPassword);
            deleteCertificateAndPersist(alias, password, truststorePath);
            setGlobalProperty(DOMIBUS_DEPLOYMENT_CLUSTERED, initialClustered);
            // Puts back what the case found, an absent domain included.
            if (previousDomain == null) {
                domainContextProvider.clearCurrentDomain();
            } else {
                domainContextProvider.setCurrentDomain(previousDomain);
            }
        }
    }

    // ----------------------------------------------------------------------------------------
    // The legacy row reconciles against the store on disk by content. The controls below
    // establish each branch over the real migration route, the one that runs the domain task, the
    // mutation arbitration and the managed transaction, rather than over a fixture of the method.
    // ----------------------------------------------------------------------------------------

    /**
     * Creates the legacy row this fixture reconciles, with the content and type the case needs. The
     * shared {@code createStore} helper reads from the classpath and fixes JKS, which cannot express
     * the invalid-material and equal-content arrangements.
     */
    private void createLegacyRow(byte[] content, String type) {
        truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
        TruststoreEntity row = new TruststoreEntity();
        row.setName(DOMIBUS_TRUSTSTORE_NAME);
        row.setType(type);
        row.setPassword("test123");
        row.setContent(content);
        truststoreDao.create(row);
        Assertions.assertTrue(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME));
    }

    /**
     * Byte-identical content is already materialized, so there is nothing to write and nothing to
     * protect with a copy. The row is consumed anyway, because leaving it would leave the migration
     * unfinished, and the file is asserted byte for byte afterwards so a write that happened to
     * reproduce the same bytes would still be visible as a changed modification time.
     */
    @Test
    public void saveStoresFromDBToDisk_equalContentConsumesTheRowWithoutWritingTheFile() throws IOException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String location = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Path storePath = Paths.get(location);
        try {
            setTruststorePassword("test123");
            byte[] onDisk = Files.readAllBytes(storePath);
            FileTime before = Files.getLastModifiedTime(storePath);
            createLegacyRow(onDisk, "JKS");

            multiDomainCryptoService.saveStoresFromDBToDisk();

            Assertions.assertFalse(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME), "equal content must consume the row");
            Assertions.assertArrayEquals(onDisk, Files.readAllBytes(storePath), "the file must not have been rewritten");
            Assertions.assertEquals(before, Files.getLastModifiedTime(storePath), "no write should have touched the destination");
        } finally {
            truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
            setTruststorePassword(initialPassword);
        }
    }

    /**
     * Different bytes are an authority conflict, whatever either side's dates say. Both versions
     * survive and the operation refuses, which is the whole of the remedy: there is no automatic
     * winner to pick, because the information that would name one was never persisted.
     */
    @Test
    public void saveStoresFromDBToDisk_differentContentConflictsAndRetainsBothVersions() throws IOException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String location = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Path storePath = Paths.get(location);
        try {
            setTruststorePassword("test123");
            byte[] onDisk = Files.readAllBytes(storePath);
            byte[] legacy = getResourceFromClasspath("keystores/gateway_truststore2.jks");
            Assertions.assertFalse(Arrays.equals(onDisk, legacy), "the two versions must differ for this to be a conflict");
            createLegacyRow(legacy, "JKS");

            Exception refusal = Assertions.assertThrows(Exception.class,
                    () -> multiDomainCryptoService.saveStoresFromDBToDisk());

            String reported = rootMessages(refusal);
            Assertions.assertTrue(reported.contains("Legacy store content conflicts"), "the refusal must name the conflict: " + reported);
            Assertions.assertTrue(reported.contains("Both versions were retained"), "the refusal must say both were kept: " + reported);
            Assertions.assertTrue(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME), "the row must survive a conflict");
            Assertions.assertArrayEquals(onDisk, Files.readAllBytes(storePath), "the file must survive a conflict untouched");
        } finally {
            truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
            setTruststorePassword(initialPassword);
        }
    }

    /** With nothing to migrate there is nothing to reconcile, and the store on disk is left alone. */
    @Test
    public void saveStoresFromDBToDisk_withNoRowIsANoOp() throws IOException {
        String location = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Path storePath = Paths.get(location);
        truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
        Assertions.assertFalse(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME));
        byte[] onDisk = Files.readAllBytes(storePath);
        FileTime before = Files.getLastModifiedTime(storePath);

        multiDomainCryptoService.saveStoresFromDBToDisk();

        Assertions.assertArrayEquals(onDisk, Files.readAllBytes(storePath));
        Assertions.assertEquals(before, Files.getLastModifiedTime(storePath));
    }

    /**
     * A destination that cannot be read is not a destination that may be replaced, and it is not an
     * absence either. The arrangement is a directory standing where the store should be: the entry
     * is unambiguously present, so no branch may read it as free, and opening it fails on any user,
     * which a permission bit would not guarantee.
     */
    @Test
    public void saveStoresFromDBToDisk_anUnreadableDestinationRetainsTheRowAndWritesNothing() throws IOException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String initialLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Path occupied = getPath("unreadable_destination.jks");
        try {
            Files.deleteIfExists(occupied);
            Files.createDirectory(occupied);
            relocateTruststore(occupied.toString(), "test123");
            createLegacyRow(getResourceFromClasspath("keystores/gateway_truststore2.jks"), "JKS");

            Assertions.assertThrows(Exception.class, () -> multiDomainCryptoService.saveStoresFromDBToDisk());

            Assertions.assertTrue(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME), "an unread destination must retain the row");
            Assertions.assertTrue(Files.isDirectory(occupied), "nothing may have been published over the occupied name");
        } finally {
            truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
            relocateTruststore(initialLocation, "test123");
            setTruststorePassword(initialPassword);
            Files.deleteIfExists(occupied);
            Files.deleteIfExists(Paths.get(occupied + ".password"));
        }
    }

    /**
     * Row bytes are validated under the effective configuration before anything consumes them, so
     * material the running node could not open never becomes the store it will try to load at the
     * next start. The destination is absent here, which is the branch that would otherwise publish.
     *
     * <p>Three ways of being unusable, because they fail in three different places and one does not
     * stand for the others. Bytes that are no store at all fail on the content. A real store the
     * effective credential does not open fails on the password, which is the coordinate the
     * validation deliberately takes from the running configuration and not from the row. A type no
     * provider registers fails before any byte is read. The mismatch between two registered types is
     * absent on purpose: the shipped JDK makes JKS and PKCS12 mutually readable, so a control built
     * on that pair could never go red and would only look like coverage.
     */
    @Test
    public void saveStoresFromDBToDisk_invalidMaterialPublishesNothingAndRetainsTheRow() throws IOException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String initialLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        String initialType = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_TYPE);
        Path absent = getPath("invalid_material_destination.jks");
        try {
            Files.deleteIfExists(absent);
            relocateTruststore(absent.toString(), "test123");
            createLegacyRow("this is not a keystore at all".getBytes(), "JKS");
            assertTheMaterialIsRefusedAndTheRowSurvives(absent, "content that is no store at all");

            // Both credential channels are set to the same wrong value, the property and the file
            // beside the store, so the refusal does not depend on which of the two the effective
            // configuration resolves through.
            Files.deleteIfExists(absent);
            relocateTruststore(absent.toString(), "not-the-password-of-this-store");
            setTruststorePassword("not-the-password-of-this-store");
            createLegacyRow(getResourceFromClasspath("keystores/gateway_truststore2.jks"), "JKS");
            assertTheMaterialIsRefusedAndTheRowSurvives(absent, "a real store the effective password does not open");

            Files.deleteIfExists(absent);
            relocateTruststore(absent.toString(), "test123");
            setTruststorePassword("test123");
            domibusPropertyProvider.setProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_TYPE, "HARMONY-NO-SUCH-STORE-TYPE");
            createLegacyRow(getResourceFromClasspath("keystores/gateway_truststore2.jks"), "JKS");
            assertTheMaterialIsRefusedAndTheRowSurvives(absent, "an effective type no provider registers");
        } finally {
            truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
            domibusPropertyProvider.setProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_TYPE, initialType);
            relocateTruststore(initialLocation, "test123");
            setTruststorePassword(initialPassword);
            Files.deleteIfExists(absent);
            Files.deleteIfExists(Paths.get(absent + ".password"));
        }
    }

    /**
     * The two effects every unusable material must have, named by the variant that arranged it so a
     * red says which of the three failed rather than that the case did.
     */
    private void assertTheMaterialIsRefusedAndTheRowSurvives(Path destination, String variant) {
        Assertions.assertThrows(Exception.class, () -> multiDomainCryptoService.saveStoresFromDBToDisk(),
                variant + ": the migration must refuse");
        Assertions.assertTrue(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME),
                variant + ": the row must be retained");
        Assertions.assertFalse(Files.exists(destination),
                variant + ": nothing must be published");
    }

    /**
     * The file and the database are not one unit and this control says exactly what that costs. The
     * call goes through the real managed persistence bean, joining a transaction this case controls
     * and then rolls back, so the publication is already on disk when the deletion is undone. What
     * an independent read then finds is the complete file and the surviving row, and the honest
     * remedy is the next pass: it meets equal content and consumes the row without writing again.
     * <p>
     * Invoking an unproxied object could not demonstrate this, because the deletion would never
     * have joined a transaction to lose.
     */
    @Test
    public void saveStoreFromDBToDisk_aRolledBackTransactionLeavesTheFileAndTheRow() throws IOException {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String initialLocation = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Path published = getPath("rolled_back_destination.jks");
        try {
            Files.deleteIfExists(published);
            relocateTruststore(published.toString(), "test123");
            byte[] legacy = getResourceFromClasspath("keystores/gateway_truststore2.jks");
            createLegacyRow(legacy, "JKS");

            TransactionTemplate rollingBack = new TransactionTemplate(transactionManager);
            rollingBack.execute(status -> {
                keystorePersistenceService.saveStoreFromDBToDisk(keystorePersistenceService.getTrustStorePersistenceInfo());
                status.setRollbackOnly();
                return null;
            });

            // observed from outside that transaction: the file landed, the row came back
            Assertions.assertTrue(Files.exists(published), "the publication is not undone by the rollback");
            Assertions.assertArrayEquals(legacy, Files.readAllBytes(published));
            Assertions.assertTrue(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME), "the deletion is undone by the rollback");

            // the retry meets equal content and finishes the reconciliation without writing again
            FileTime afterPublication = Files.getLastModifiedTime(published);
            new TransactionTemplate(transactionManager).execute(status -> {
                keystorePersistenceService.saveStoreFromDBToDisk(keystorePersistenceService.getTrustStorePersistenceInfo());
                return null;
            });

            Assertions.assertFalse(truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME), "the retry consumes the row");
            Assertions.assertEquals(afterPublication, Files.getLastModifiedTime(published), "the retry writes nothing");
        } finally {
            truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
            relocateTruststore(initialLocation, "test123");
            setTruststorePassword(initialPassword);
            Files.deleteIfExists(published);
            Files.deleteIfExists(Paths.get(published + ".password"));
        }
    }

    /**
     * The migration and an ordinary operator mutation are different families reaching the same
     * store, and they cross one boundary. This case runs clustered, so the boundary is the
     * lock row rather than a JVM monitor, and it observes the two properties that follow from that
     * through connections of their own.
     *
     * <p>The migration is entered here through the coordinator with the real managed persistence
     * bean as its body, and it flushes inside that same transaction before the pause. That is a
     * deliberate separation of responsibilities and its price is stated: what this case proves is
     * the coordinator, the real transaction and the real migration. It does not cover the wiring
     * from {@code CertificateServiceImpl.saveStoresFromDBToDisk}, because that entry cannot be
     * nested inside a boundary this case is holding: the coordinator refuses an operation arriving
     * inside an open transaction, by design.
     *
     * <p>The deletion belongs to the protected unit. Flushed and therefore no longer a pending
     * change in a persistence context, it is still invisible to an independent transaction while
     * the unit holds, and it is gone from another independent transaction once the unit commits.
     *
     * <p>The exclusion is real. While the unit holds, an ordinary mutation is refused, and what is
     * asserted is the refusal's own cause, a genuine failure to acquire, never that a wait of some
     * duration took place. The engine's lock-wait bound decides when that refusal arrives and is not
     * the oracle. The mutation then succeeds once the unit is done, which is the positive half of
     * the same observation and needs no waiting caller at all.
     */
    @Test
    public void saveStoresFromDBToDisk_theProtectedUnitExcludesAnOrdinaryMutationUntilItCommits() throws Exception {
        String initialPassword = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        String initialClustered = domibusPropertyProvider.getProperty(DOMIBUS_DEPLOYMENT_CLUSTERED);
        String location = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        Domain previousDomain = domainContextProvider.getCurrentDomainSafely();
        String alias = "b4-contention-gw";
        CountDownLatch unitHolding = new CountDownLatch(1);
        CountDownLatch releaseUnit = new CountDownLatch(1);
        CountDownLatch unitFinished = new CountDownLatch(1);
        List<Throwable> workerFailures = new CopyOnWriteArrayList<>();
        List<Thread> workers = new ArrayList<>();
        TransactionTemplate independent = new TransactionTemplate(transactionManager);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try {
            Assertions.assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "the boundary refuses a caller that arrives inside a transaction, so this case opens none");
            setGlobalProperty(DOMIBUS_DEPLOYMENT_CLUSTERED, "true");
            domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
            Assertions.assertEquals("true", domibusPropertyProvider.getProperty(DOMIBUS_DEPLOYMENT_CLUSTERED),
                    "the arbitration only takes the lock row when the deployment is clustered");

            setTruststorePassword("test123");
            createLegacyRow(Files.readAllBytes(Paths.get(location)), "JKS");

            Thread migration = new Thread(() -> {
                try {
                    domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
                    storeMutationCoordinator.run(() -> {
                        keystorePersistenceService.saveStoreFromDBToDisk(
                                keystorePersistenceService.getTrustStorePersistenceInfo());
                        // flushed inside the unit's own transaction, so what the independent read
                        // below meets is a real uncommitted delete and not a change still sitting
                        // in a persistence context
                        entityManager.flush();
                        unitHolding.countDown();
                        awaitQuietly(releaseUnit);
                    });
                } catch (Throwable failure) {
                    workerFailures.add(failure);
                    unitHolding.countDown();
                } finally {
                    unitFinished.countDown();
                }
            });
            workers.add(migration);
            migration.start();

            Assertions.assertTrue(unitHolding.await(60, TimeUnit.SECONDS),
                    "the migration never reached its pause, so this case could not be prepared");
            Assertions.assertIterableEquals(List.of(), workerFailures,
                    "the migration must reach its pause cleanly, failures were: " + workerFailures);

            Boolean visibleWhileHeld = independent.execute(status ->
                    truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME));
            Assertions.assertEquals(Boolean.TRUE, visibleWhileHeld,
                    "the deletion belongs to the unit, so it is invisible outside it until that unit commits");

            Throwable refusal = Assertions.assertThrows(Throwable.class, () -> addNewCertificate(alias),
                    "an ordinary mutation may not enter the store while the migration's unit holds the boundary");
            Assertions.assertTrue(acquisitionFailureIn(refusal),
                    "the refusal must be a real failure to acquire and not any failure at all, was: "
                            + causeChain(refusal));
            Assertions.assertEquals(Boolean.TRUE, independent.execute(status ->
                            truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME)),
                    "the refused mutation changed nothing about the unit still holding");

            releaseUnit.countDown();
            Assertions.assertTrue(unitFinished.await(60, TimeUnit.SECONDS), "the migration's unit never ended");
            migration.join(60_000);
            Assertions.assertIterableEquals(List.of(), workerFailures,
                    "the migration must complete cleanly, failures were: " + workerFailures);

            Assertions.assertEquals(Boolean.FALSE, independent.execute(status ->
                            truststoreDao.existsWithName(DOMIBUS_TRUSTSTORE_NAME)),
                    "the deletion commits with the unit that took the lock, so it is visible once that unit ends");

            addNewCertificate(alias);
            List<TrustStoreEntry> entries = multiDomainCryptoService.getTrustStoreEntries(domain);
            Assertions.assertTrue(entries.stream().anyMatch(entry -> entry.getName().equals(alias)),
                    "the same mutation succeeds once the boundary is free");
            checkDiskFileinSyncWithMemoryStore();
            for (Thread worker : workers) {
                Assertions.assertFalse(worker.isAlive(), "every worker must have ended before this case does");
            }
        } finally {
            // Reaping and restoring only. An assertion here would mask whatever sent the case this
            // way, and the workers must be reaped whichever assertion above failed.
            releaseUnit.countDown();
            for (Thread worker : workers) {
                worker.join(60_000);
            }
            truststoreDao.deleteByName(DOMIBUS_TRUSTSTORE_NAME);
            setTruststorePassword(initialPassword);
            setGlobalProperty(DOMIBUS_DEPLOYMENT_CLUSTERED, initialClustered);
            // Puts back what the case found, an absent domain included.
            if (previousDomain == null) {
                domainContextProvider.clearCurrentDomain();
            } else {
                domainContextProvider.setCurrentDomain(previousDomain);
            }
        }
    }

    /** Waits without letting an interruption pass as a completed wait. */
    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Whether the failure came from the persistence layer failing to take the row, which is what
     * separates a real exclusion from any other refusal. The engine code is not asserted.
     */
    private static boolean acquisitionFailureIn(Throwable failure) {
        for (Throwable link = failure; link != null && link.getCause() != link; link = link.getCause()) {
            if (link instanceof PersistenceException
                    || link instanceof DataAccessException
                    || link instanceof SQLException) {
                return true;
            }
        }
        return false;
    }

    /** The chain of types, so a refusal that is not the expected one says what it was. */
    private static String causeChain(Throwable failure) {
        StringBuilder chain = new StringBuilder();
        for (Throwable link = failure; link != null && link.getCause() != link; link = link.getCause()) {
            chain.append(link.getClass().getSimpleName()).append(" <- ");
        }
        return chain.toString();
    }

    /** Every message of the chain, so an assertion on wording cannot miss it by one wrapper. */
    private static String rootMessages(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        for (Throwable link = failure; link != null; link = link.getCause()) {
            messages.append(link.getMessage()).append('\n');
            if (link.getCause() == link) {
                break;
            }
        }
        return messages.toString();
    }
}
