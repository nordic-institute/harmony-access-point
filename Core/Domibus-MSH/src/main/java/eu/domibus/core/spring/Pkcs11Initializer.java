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
    private static final int PROVIDER_WAS_ALREADY_CONFIGURED = -1;
    private final String pkcs11ConfigPath;

    public Pkcs11Initializer(PropertySource propertySource) {
        pkcs11ConfigPath = (String) propertySource.getProperty(DOMIBUS_EXTENSION_IAM_PKCS11_CONFIGURATION_FILE);
    }

    public Provider register () {
        LOG.info("Registering the HSM provider based on [{}] at the last position in the list of security providers.", SUN_PKCS_11);
        Provider p = Security.getProvider(SUN_PKCS_11);
        p = p.configure(pkcs11ConfigPath);
        if (Security.addProvider(p) == PROVIDER_WAS_ALREADY_CONFIGURED) {
            String providerNames = Arrays.stream(Security.getProviders()).map(Provider::getName).collect(Collectors.joining(","));
            LOG.debug("The SunPKCS11 provider was already configured. Available providers are [{}]", providerNames);
        }
        return p;
    }
}
