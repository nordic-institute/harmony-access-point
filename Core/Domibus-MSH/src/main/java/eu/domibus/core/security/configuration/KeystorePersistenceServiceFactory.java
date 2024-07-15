package eu.domibus.core.security.configuration;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.api.util.FileServiceUtil;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.certificate.KeyStorePersistenceServiceImpl;
import eu.domibus.core.certificate.pkcs11.HsmKeyStorePersistenceServiceImpl;
import eu.domibus.core.crypto.TruststoreDao;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.util.backup.BackupService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_AUTHENTICATION_IDENTIFIER;
import static eu.domibus.core.crypto.spi.AbstractCryptoServiceSpi.PKCS11_AUTHENTICATION_SPI;

/**
 * @author G. Maier
 * @since 5.2
 */
@Service
public class KeystorePersistenceServiceFactory {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(KeystorePersistenceServiceFactory.class);

    private final CertificateHelper certificateHelper;

    protected final TruststoreDao truststoreDao;

    private final PasswordDecryptionService passwordDecryptionService;

    private final DomainContextProvider domainContextProvider;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DomibusRawPropertyProvider domibusRawPropertyProvider;

    private final BackupService backupService;

    private final FileServiceUtil fileServiceUtil;

    public KeystorePersistenceServiceFactory(CertificateHelper certificateHelper, TruststoreDao truststoreDao, PasswordDecryptionService passwordDecryptionService, DomainContextProvider domainContextProvider, DomibusPropertyProvider domibusPropertyProvider, DomibusRawPropertyProvider domibusRawPropertyProvider, BackupService backupService, FileServiceUtil fileServiceUtil) {
        this.certificateHelper = certificateHelper;
        this.truststoreDao = truststoreDao;
        this.passwordDecryptionService = passwordDecryptionService;
        this.domainContextProvider = domainContextProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusRawPropertyProvider = domibusRawPropertyProvider;
        this.backupService = backupService;
        this.fileServiceUtil = fileServiceUtil;
    }

    public KeystorePersistenceService getKeystorePersistenceService (Domain domain) {
        LOG.debug("Instantiating the KeystorePersistenceService for domain [{}]", domain);
        if (PKCS11_AUTHENTICATION_SPI.equals(domibusPropertyProvider.getProperty(domain, DOMIBUS_EXTENSION_IAM_AUTHENTICATION_IDENTIFIER))) {
            HsmKeyStorePersistenceServiceImpl pkcs11KeyStorePersistenceService = new HsmKeyStorePersistenceServiceImpl(certificateHelper, truststoreDao, passwordDecryptionService, domainContextProvider, domibusPropertyProvider, domibusRawPropertyProvider, backupService, fileServiceUtil);
            pkcs11KeyStorePersistenceService.init();
            return pkcs11KeyStorePersistenceService;
        }
        return new KeyStorePersistenceServiceImpl(certificateHelper, truststoreDao, passwordDecryptionService, domainContextProvider, domibusPropertyProvider, domibusRawPropertyProvider, backupService, fileServiceUtil);
    }
}
