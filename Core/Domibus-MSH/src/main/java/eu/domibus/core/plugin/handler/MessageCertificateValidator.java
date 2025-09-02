package eu.domibus.core.plugin.handler;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

/**
 * @author Arun Raj
 * @since 5.2
 */
@Service
public class MessageCertificateValidator {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageCertificateValidator.class);

    private final MultiDomainCryptoService multiDomainCryptoService;

    private final DomainContextProvider domainProvider;

    public MessageCertificateValidator(MultiDomainCryptoService multiDomainCryptoService, DomainContextProvider domainProvider) {
        this.multiDomainCryptoService = multiDomainCryptoService;
        this.domainProvider = domainProvider;
    }

    public void validateValidTrustStoreIsPresent(){
        Domain currentDomain = domainProvider.getCurrentDomain();
        if (multiDomainCryptoService.getTrustStore(currentDomain) == null) {
            LOG.error("No valid trust store found in domain:[{}] to process the message.", currentDomain.getName());
            throw new CryptoException("No valid trust store found in domain:[" + currentDomain.getName() + "] to process the message.");
        }
    }
}
