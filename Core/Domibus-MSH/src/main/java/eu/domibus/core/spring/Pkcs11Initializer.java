package eu.domibus.core.spring;

import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.security.Provider;
import java.security.Security;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * @author G. Maier
 * @since 5/21/24
 */
public class Pkcs11Initializer {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(Pkcs11Initializer.class);
    static final String SUN_PKCS_11 = "SunPKCS11";
    private static final int PROVIDER_WAS_ALREADY_CONFIGURED = -1;

    public Provider register (String providerName, String pkcs11ConfigPath) {
        LOG.info("Searching for HSM provider [{}]", providerName);
        Provider provider = Security.getProvider(providerName);
        if (provider == null) {
            if (StringUtils.isNotBlank(providerName)) {
                String providerNames = Arrays.stream(Security.getProviders()).map(Provider::getName).collect(Collectors.joining(","));
                throw new DomibusPropertyException(String.format("The security provider [%s] was not found. The available security providers are [%s]",
                        providerName, providerNames));
            }
            LOG.info("The HSM provider was not created yet. Registering a new [{}] HSM provider based on [{}] at the last position in the list of security providers.", SUN_PKCS_11, pkcs11ConfigPath);
            provider = Security.getProvider(SUN_PKCS_11);
            provider = provider.configure(pkcs11ConfigPath);
            if (Security.addProvider(provider) == PROVIDER_WAS_ALREADY_CONFIGURED) {
                String providerNames = Arrays.stream(Security.getProviders()).map(Provider::getName).collect(Collectors.joining(","));
                LOG.debug("The [{}] provider was already configured. Available providers are [{}]", SUN_PKCS_11, providerNames);
            }
        } else {
            LOG.info("HSM provider found, ignoring configuration file [{}] ", pkcs11ConfigPath);
        }
        return provider;
    }
}
