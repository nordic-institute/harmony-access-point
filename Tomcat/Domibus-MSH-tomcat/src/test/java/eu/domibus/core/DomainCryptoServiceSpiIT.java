package eu.domibus.core;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.core.crypto.spi.AbstractCryptoServiceSpi;
import eu.domibus.core.crypto.spi.DomainCryptoServiceSpi;
import eu.domibus.core.crypto.spi.DomainSpi;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

/**
 * @author François Gautier
 * @since 5.1
 */

public class DomainCryptoServiceSpiIT extends AbstractTomcatTestIT {

    @Autowired
    private Map<String, DomainCryptoServiceSpi> domainCryptoServiceSpiBeanMap;

    @ParameterizedTest
    @ValueSource(strings = {AbstractCryptoServiceSpi.DEFAULT_AUTHENTICATION_SPI, AbstractCryptoServiceSpi.PKCS11_AUTHENTICATION_SPI})
    public void domainCryptoServiceSpi_init(String beanToTest) {
        DomainCryptoServiceSpi domainCryptoServiceSpi = domainCryptoServiceSpiBeanMap.get(beanToTest);
        Assertions.assertThrows(DomibusCertificateException.class, domainCryptoServiceSpi::getKeyStore);
        Assertions.assertThrows(DomibusCertificateException.class, domainCryptoServiceSpi::getTrustStore);

        domainCryptoServiceSpi.setDomain(new DomainSpi("default", "default"));
        domainCryptoServiceSpi.init();
        Assertions.assertNotNull(domainCryptoServiceSpi.getKeyStore());
        Assertions.assertNotNull(domainCryptoServiceSpi.getTrustStore());
    }
}
