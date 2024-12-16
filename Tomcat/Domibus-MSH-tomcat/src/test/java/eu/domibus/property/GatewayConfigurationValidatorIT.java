package eu.domibus.property;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.core.property.GatewayConfigurationValidator;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * @author François Gautier
 * @since 5.1
 */
public class GatewayConfigurationValidatorIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(GatewayConfigurationValidatorIT.class);

    @Autowired
    GatewayConfigurationValidator gatewayConfigurationValidator;

    @Autowired
    DomainContextProvider domainContextProvider;

    @Test
    public void validateCertificates() {
        gatewayConfigurationValidator.validateCertificates();

        Assertions.assertNull(LOG.getMDC(DomibusLogger.MDC_DOMAIN));
    }
}
