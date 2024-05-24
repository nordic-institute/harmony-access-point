package eu.domibus.core.spring;

import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.core.env.PropertySource;

import java.security.Provider;
import java.security.Security;
import java.util.Arrays;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_IAM_PKCS11_CONFIGURATION_FILE;

/**
 * @author G. Maier
 * @since 5/21/24
 */
public class Pkcs11Initializer {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(Pkcs11Initializer.class);
    private static final String SUN_PKCS_11 = "SunPKCS11";
    private final String pkcs11ConfigPath;

    public Pkcs11Initializer(PropertySource propertySource) {
        pkcs11ConfigPath = (String) propertySource.getProperty(DOMIBUS_EXTENSION_IAM_PKCS11_CONFIGURATION_FILE);
    }

    public Provider register () {
        LOG.info("Registering the HSM provider based on [{}] at the last position in the list of security providers.", SUN_PKCS_11);
        Provider p = Security.getProvider(SUN_PKCS_11);
        p = p.configure(pkcs11ConfigPath);
        if (-1 == Security.addProvider(p)) {
            String providerNames = Arrays.stream(Security.getProviders()).map(Provider::getName).collect(Collectors.joining(","));
            LOG.error("Could not configure SunPKCS11 provider from the provided configuration at [{}] as defined by the property [{}]. Available providers are [{}]", pkcs11ConfigPath, DOMIBUS_EXTENSION_IAM_PKCS11_CONFIGURATION_FILE, providerNames);
            throw new DomibusPropertyException(String.format("Could not configure SunPKCS11 provider from the provided configuration at [%s] as defined by the property [%s]", pkcs11ConfigPath, DOMIBUS_EXTENSION_IAM_PKCS11_CONFIGURATION_FILE));
        }
        return p;
    }
}
