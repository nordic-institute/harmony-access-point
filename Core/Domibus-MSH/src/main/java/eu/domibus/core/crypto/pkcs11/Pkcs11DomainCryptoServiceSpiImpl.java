package eu.domibus.core.crypto.pkcs11;

import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.crypto.DomibusCryptoType;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.party.PartyService;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.FileServiceUtil;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.crypto.DefaultDomainCryptoServiceSpiImpl;
import eu.domibus.core.crypto.SecurityProfileValidatorService;
import eu.domibus.core.crypto.spi.DomainSpi;
import eu.domibus.core.crypto.spi.DomibusCertificateSpiException;
import eu.domibus.core.util.SecurityUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.*;
import java.security.cert.CertificateException;
import java.util.Arrays;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.crypto.spi.AbstractCryptoServiceSpi.PKCS11_AUTHENTICATION_SPI;

/**
 * @author G. Maier
 * @since 5.2
 */

@Component
@Scope(BeanDefinition.SCOPE_PROTOTYPE)
@Qualifier(PKCS11_AUTHENTICATION_SPI)
public class Pkcs11DomainCryptoServiceSpiImpl extends DefaultDomainCryptoServiceSpiImpl {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(Pkcs11DomainCryptoServiceSpiImpl.class);
    private char[] userPin;
    private Provider provider;

    public Pkcs11DomainCryptoServiceSpiImpl(DomibusPropertyProvider domibusPropertyProvider, CertificateService certificateService, SignalService signalService,
                                            DomibusCoreMapper coreMapper, DomibusTaskExecutor domainTaskExecutor, SecurityUtilImpl securityUtil,
                                            SecurityProfileValidatorService securityProfileValidatorService, KeystorePersistenceService keystorePersistenceService,
                                            CertificateHelper certificateHelper, FileServiceUtil fileServiceUtil, AuditService auditService, ObjectProvider<DomibusCryptoType> domibusCryptoTypes, PartyService partyService) {
        super(domibusPropertyProvider, certificateService, signalService, coreMapper, domainTaskExecutor, securityUtil, securityProfileValidatorService, keystorePersistenceService, certificateHelper, fileServiceUtil, auditService, domibusCryptoTypes, partyService);
    }

    @Override
    public void init() {
        super.init();
        String providerName = domibusPropertyProvider.getProperty(DOMIBUS_EXTENSION_IAM_PKCS11_PROVIDER_NAME);
        provider = Security.getProvider(providerName);
        if (provider == null) {
            String providerNames = Arrays.stream(Security.getProviders()).map(Provider::getName).collect(Collectors.joining(","));
            LOG.error("Security provider named [{}] defined by the property [{}] for PKCS11 was not found among the providers present [{}]",
                    providerName, DOMIBUS_EXTENSION_IAM_PKCS11_PROVIDER_NAME, providerNames);
            throw new DomibusPropertyException(String.format("Security provider defined by the property [%s] for PKCS11, see the logs for details", DOMIBUS_EXTENSION_IAM_PKCS11_PROVIDER_NAME));
        }
        String pin = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        if (StringUtils.isEmpty(pin)) {
            throw new DomibusPropertyException(String.format("The property [%s] cannot be empty", DOMIBUS_SECURITY_KEYSTORE_PASSWORD));
        }
        userPin = pin.toCharArray();
    }

    @Override
    public String getIdentifier() {
        return PKCS11_AUTHENTICATION_SPI;
    }

    @Override
    public KeyStore getKeyStore() {
        try {
            KeyStore ks = KeyStore.getInstance("PKCS11", provider);
            ks.load(null, userPin);
            return ks;
        } catch (KeyStoreException | IOException | NoSuchAlgorithmException | CertificateException e) {
            throw new DomibusCertificateSpiException("Could not load key store", e);
        }
    }


    //TODO: override: (EDELIVERY-13017)
    //doAddCertificates
    //getPrivateKey
    //getMerlinForSingleLegacyAlias()
    //getPrivateKey(PublicKey publicKey, CallbackHandler callbackHandler)
    //getPrivateKey(String identifier, String password)
    //getPrivateKey(X509Certificate certificate, CallbackHandler callbackHandler)
    //getPrivateKeyPassword
    //getX509Certificates
    //getX509Identifier
    //refreshKeyStore()
}
