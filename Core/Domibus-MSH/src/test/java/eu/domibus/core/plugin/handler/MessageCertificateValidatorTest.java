package eu.domibus.core.plugin.handler;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.MultiDomainCryptoService;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * @author Arun Raj
 * @since 5.2
 */
@ExtendWith(JMockitExtension.class)
class MessageCertificateValidatorTest {

    @Injectable
    private MultiDomainCryptoService multiDomainCryptoService;

    @Injectable
    private DomainContextProvider domainProvider;

    @Tested
    private MessageCertificateValidator messageCertificateValidator;

    @Test
    void validateValidTrustStoreIsPresent() {
        final Domain currentDomain = new Domain("DEFAULT", "default");
        new Expectations() {{

            domainProvider.getCurrentDomain();
            result = currentDomain;

            multiDomainCryptoService.getTrustStore(currentDomain);
            result = null;
        }};

        CryptoException cryptoException = Assertions.assertThrows(CryptoException.class, () -> messageCertificateValidator.validateValidTrustStoreIsPresent(), "Expected CryptoException when truststore is null.");
    }
}