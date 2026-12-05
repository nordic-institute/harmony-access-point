package eu.domibus.core;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.crypto.SameResourceCryptoException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.certificate.Certificate;
import eu.domibus.core.certificate.CertificateDaoImpl;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.certificate.CertificateServiceImpl;
import eu.domibus.core.crypto.MultiDomainCryptoServiceImpl;
import eu.domibus.core.crypto.TruststoreDao;
import eu.domibus.core.util.SecurityUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.PKIUtil;
import org.apache.commons.collections.EnumerationUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.cert.X509Certificate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD;
import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_TRUSTSTORE_NAME;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Ion Perpegel
 * @since 5.0
 */

public class MultiDomainCryptoServiceBase extends AbstractTomcatTestIT {
    public static final String KEYSTORES = "keystores";

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MultiDomainCryptoServiceBase.class);

    protected PKIUtil pkiUtil = new PKIUtil();

    @Autowired
    MultiDomainCryptoServiceImpl multiDomainCryptoService;

    @Autowired
    TruststoreDao truststoreDao;

    @Autowired
    CertificateServiceImpl certificateService;

    @Autowired
    DomibusConfigurationService domibusConfigurationService;

    @Autowired
    CertificateDaoImpl certificateDao;

    @Autowired
    CertificateHelper certificateHelper;

    @Autowired
    KeystorePersistenceService keystorePersistenceService;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    KeystorePersistenceService getKeystorePersistenceService;

    @Autowired
    SecurityUtilImpl securityUtil;

    Domain domain;
    String location, back;

    String backUpTruststoreLocation;

    @BeforeEach
    public final void doBefore() throws IOException {
        domain = DomainService.DEFAULT_DOMAIN;

        final LocalDateTime localDateTime = LocalDateTime.of(0, 1, 1, 0, 0);
        final LocalDateTime offset = localDateTime.minusDays(15);
        final LocalDateTime notification = localDateTime.minusDays(7);
        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        List<Certificate> certs2 = certificateDao.findExpiredToNotifyAsAlert(getDate(notification), getDate(offset));
        certificateDao.deleteAll(certs2);

        resetInitialTruststore();

        // back-up initial trust file
        if (backUpTruststoreLocation == null) {
            backUpTruststoreLocation = domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        } else {
            relocateTruststore(backUpTruststoreLocation, "test123");
        }
    }

    Path getPath(String newStoreName) {
        return Paths.get(domibusConfigurationService.getConfigLocation(), "domains", domain.getCode(), KEYSTORES, newStoreName);
    }

    /**
     * Sets the truststore password property and writes the password file beside the current store,
     * because the shipped custody chain reads store passwords from the file beside the store, not
     * from a property the operator does not govern.
     */
    void setTruststorePassword(String password) {
        domibusPropertyProvider.setProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, password);
        writeStorePasswordFile(domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION), password);
    }

    /**
     * Points the truststore location at another store file and gives that store the password file
     * the custody chain will read at the next load.
     */
    void relocateTruststore(String newLocation, String storePassword) {
        domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, newLocation);
        writeStorePasswordFile(newLocation, storePassword);
    }

    void writeStorePasswordFile(String storeLocation, String password) {
        try {
            Files.writeString(Paths.get(storeLocation + ".password"), password);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the store password file beside " + storeLocation, e);
        }
    }

    void removeCertificate(String name) {
        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        boolean removed = multiDomainCryptoService.removeCertificate(domainContextProvider.getCurrentDomain(), name);
        Assertions.assertTrue(removed);
    }

    void addNewCertificate(String alias) {
        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        final X509Certificate x509Certificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(10L),
                "CN=" + alias + ",OU=Domibus,O=eDelivery,C=EU",
                DateUtils.addDays(Calendar.getInstance().getTime(), -1),
                DateUtils.addDays(Calendar.getInstance().getTime(), 100));
        boolean added = multiDomainCryptoService.addCertificate(domainContextProvider.getCurrentDomain(), x509Certificate, alias, true);
        Assertions.assertTrue(added);
        checkDiskFileinSyncWithMemoryStore();
    }

    /**
     * The only outcome tolerated here is that nothing needed doing: the store on disk already
     * holds what this would restore. Every other failure escapes, because a case that runs on a
     * store its preparation could not put there is measuring something else, and a preparation
     * that says so only in a log line is how that goes unnoticed.
     */
    protected void resetInitialTruststore() throws IOException {
        String storePassword = "test123";
        //make sure we set the password in the properties file; other tests might have changed it
        setTruststorePassword(storePassword);

        byte[] content = getResourceFromClasspath("keystores/gateway_truststore_original.jks");
        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(DOMIBUS_TRUSTSTORE_NAME, "gateway_truststore.jks", content, storePassword);
        try {
            multiDomainCryptoService.replaceTrustStore(domain, storeInfo);
        } catch (SameResourceCryptoException alreadyHoldsIt) {
            LOG.info(alreadyHoldsIt.getMessage());
        }
    }

    private Date getDate(LocalDateTime localDateTime1) {
        return Date.from(localDateTime1.atZone(ZoneOffset.UTC).toInstant());
    }

    void runThreads(List<Runnable> tasks) {
        List<Thread> threads = new ArrayList<>();

        for (Runnable task : tasks) {
            Runnable runnable = () -> {
                LOG.info("Starting thread execution");
                task.run();
                LOG.info("Ending thread execution");
            };
            Thread t = new Thread(runnable);
            threads.add(t);
            t.start();
        }

        for (Thread t : threads) {
            try {
                t.join();
            } catch (InterruptedException e) {
                LOG.error("Thread join stopped", e);
            }
        }

    }

    void doCheckDiskFileinSyncWithMemoryStore(boolean inSync) {
        KeyStoreContentInfo info = getKeystorePersistenceService.loadStore(getKeystorePersistenceService.getTrustStorePersistenceInfo());
        KeyStore storeOnDisk = certificateService.loadStore(info);
        KeyStore memoryStore = multiDomainCryptoService.getTrustStore(domain);
        boolean inSyncActual = securityUtil.areKeystoresIdentical(memoryStore, storeOnDisk);
        try {
            assertEquals(inSync, inSyncActual,
                    String.format("The keyStore on disk and the one in memory should be [%s]:\nstoreOnDisk=[%s]\nmemoryStore=[%s]",
                            inSync ? "identical" : "different",
                            EnumerationUtils.toList(storeOnDisk.aliases()),
                            EnumerationUtils.toList(memoryStore.aliases())));
        } catch (KeyStoreException e) {
            throw new RuntimeException("Couldn't read the aliases in the keystore", e);
        }
    }

    void checkDiskFileinSyncWithMemoryStore() {
        doCheckDiskFileinSyncWithMemoryStore(true);
    }

    void checkDiskFileinSyncWithMemoryStore(boolean inSync) {
        doCheckDiskFileinSyncWithMemoryStore(inSync);
    }
}
