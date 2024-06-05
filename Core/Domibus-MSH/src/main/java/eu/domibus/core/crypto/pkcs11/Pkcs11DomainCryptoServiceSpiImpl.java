package eu.domibus.core.crypto.pkcs11;

import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.crypto.DomibusCryptoType;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.party.PartyService;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.FileServiceUtil;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.crypto.DefaultDomainCryptoServiceSpiImpl;
import eu.domibus.core.crypto.SecurityProfileValidatorService;
import eu.domibus.core.util.SecurityUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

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

    public Pkcs11DomainCryptoServiceSpiImpl(DomibusPropertyProvider domibusPropertyProvider, CertificateService certificateService, SignalService signalService,
                                            DomibusCoreMapper coreMapper, DomibusTaskExecutor domainTaskExecutor, SecurityUtilImpl securityUtil,
                                            SecurityProfileValidatorService securityProfileValidatorService, KeystorePersistenceService keystorePersistenceService,
                                            CertificateHelper certificateHelper, FileServiceUtil fileServiceUtil, AuditService auditService, ObjectProvider<DomibusCryptoType> domibusCryptoTypes, PartyService partyService) {
        super(domibusPropertyProvider, certificateService, signalService, coreMapper, domainTaskExecutor, securityUtil, securityProfileValidatorService, keystorePersistenceService, certificateHelper, fileServiceUtil, auditService, domibusCryptoTypes, partyService);
    }

    @Override
    public String getIdentifier() {
        return PKCS11_AUTHENTICATION_SPI;
    }

}
