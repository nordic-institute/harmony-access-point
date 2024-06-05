package eu.domibus.core.security.configuration;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.api.util.FileServiceUtil;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.certificate.KeyStorePersistenceServiceImpl;
import eu.domibus.core.certificate.pkcs11.Pkcs11KeyStorePersistenceServiceImpl;
import eu.domibus.core.crypto.TruststoreDao;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.util.backup.BackupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_AUTHENTICATION_IDENTIFIER;
import static eu.domibus.core.crypto.spi.AbstractCryptoServiceSpi.PKCS11_AUTHENTICATION_SPI;

/**
 * @author G. Maier
 * @since 5.2
 */
@Configuration
public class CryptoConfiguration {

    @Autowired
    private CertificateHelper certificateHelper;

    @Autowired
    protected TruststoreDao truststoreDao;

    @Autowired
    private PasswordDecryptionService passwordDecryptionService;

    @Autowired
    private DomainContextProvider domainContextProvider;

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    private DomibusRawPropertyProvider domibusRawPropertyProvider;

    @Autowired
    private BackupService backupService;

    @Autowired
    private FileServiceUtil fileServiceUtil;

    @Bean
    public KeystorePersistenceService getKeystorePersistenceService () {
        if (PKCS11_AUTHENTICATION_SPI.equals(domibusPropertyProvider.getProperty(DOMIBUS_EXTENSION_IAM_AUTHENTICATION_IDENTIFIER))) {
            Pkcs11KeyStorePersistenceServiceImpl pkcs11KeyStorePersistenceService = new Pkcs11KeyStorePersistenceServiceImpl(certificateHelper, truststoreDao, passwordDecryptionService, domainContextProvider, domibusPropertyProvider, domibusRawPropertyProvider, backupService, fileServiceUtil);
            pkcs11KeyStorePersistenceService.init();
            return pkcs11KeyStorePersistenceService;
        }
        return new KeyStorePersistenceServiceImpl(certificateHelper, truststoreDao, passwordDecryptionService, domainContextProvider, domibusPropertyProvider, domibusRawPropertyProvider, backupService, fileServiceUtil);
    }
}
