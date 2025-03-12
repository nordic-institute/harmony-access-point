package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import java.io.File;

/**
 * @author Cosmin Baciu
 * @since 5.2
 *
 * Helper class for Domibus configuration service
 */
public class DomibusConfigurationServiceUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusConfigurationServiceUtil.class);

    public static String getConfigurationFileName() {
        return DomibusPropertyProvider.DOMIBUS_PROPERTY_FILE;
    }

    public static String getConfigurationFileName(Domain domain, boolean isSingleTenantAware) {
        String propertyFileName;
        if (domain == null) {
            throw new DomibusPropertyException("Cannot call this method with null domain.");
        }
        if (isSingleTenantAware) {
            propertyFileName = getConfigurationFileName();
        } else {
            propertyFileName = getDomainConfigurationFileName(domain);
        }
        LOG.debug("Using property file [{}]", propertyFileName);

        return propertyFileName;
    }

    protected static String getDomainConfigurationFileName(Domain domain) {
        return DomainService.DOMAINS_HOME + File.separator + domain.getCode() +
                File.separator + domain.getCode() + '-' + DomibusPropertyProvider.DOMIBUS_PROPERTY_FILE;
    }

    public static String getSuperConfigurationFileName() {
        return DomainService.DOMAINS_HOME + File.separator + "super-" + DomibusPropertyProvider.DOMIBUS_PROPERTY_FILE;
    }
}
