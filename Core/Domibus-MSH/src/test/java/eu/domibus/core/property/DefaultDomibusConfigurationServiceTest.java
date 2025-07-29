package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLoggerFactory;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static eu.domibus.ext.services.DomibusPropertyManagerExt.DOMAINS_HOME;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
@ExtendWith(JMockitExtension.class)
public class DefaultDomibusConfigurationServiceTest {
    
    protected static final String FILE_SEPARATOR = "/";

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    PropertyRetrieveManager propertyRetrieveManager;

    @Injectable
    PrimitivePropertyTypesManager primitivePropertyTypesManager;

    @Injectable
    DomibusLoggerFactory domibusLoggerFactory;

    @Tested
    DefaultDomibusConfigurationService defaultDomibusConfigurationService;

    @Test
    public void getConfigurationFileName() {
        Assertions.assertEquals(DomibusPropertyProvider.DOMIBUS_PROPERTY_FILE, defaultDomibusConfigurationService.getConfigurationFileName());
    }

    @Test
    public void getConfigurationFileNameDefaultDomain() {
        String domainConfigFile = "domains"+FILE_SEPARATOR+"default"+FILE_SEPARATOR+"default-domibus.properties";

        final String configurationFileName = defaultDomibusConfigurationService.getConfigurationFileName(DomainService.DEFAULT_DOMAIN);
        Assertions.assertEquals(domainConfigFile, configurationFileName);
    }

    @Test
    public void getConfigurationFileNameCustomDomain() {
        String domainConfigFile = "domains"+FILE_SEPARATOR+"custom"+FILE_SEPARATOR+"custom-domibus.properties";
        Domain domain = new Domain("custom", "My Custom Domain");

        final String configurationFileName = defaultDomibusConfigurationService.getConfigurationFileName(domain);
        Assertions.assertEquals(domainConfigFile, configurationFileName);
    }

    @Test
    public void getDomainConfigurationFileName(@Injectable Domain domain) {
        String myDomain = "myDomain";
        new Expectations() {{
            domain.getCode();
            result = myDomain;
        }};

        final String domainConfigurationFileName = defaultDomibusConfigurationService.getDomainConfigurationFileName(domain);
        Assertions.assertEquals(DOMAINS_HOME + FILE_SEPARATOR + "myDomain" + FILE_SEPARATOR + "myDomain-" + DomibusPropertyProvider.DOMIBUS_PROPERTY_FILE, domainConfigurationFileName);
    }
}
