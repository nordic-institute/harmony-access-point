package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.multitenancy.DomainContextProviderImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.StringUtils.trim;

/**
 * Utility class for Dynamic Discovery
 *
 * @author Lucian FURCA
 * @since 5.1
 */
@Service
public class DynamicDiscoveryUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryUtil.class);

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected final SecurityProfileProvider securityProfileProvider;
    private final DomainContextProviderImpl domainContextProviderImpl;
    private final SecurityProfileHelper securityProfileHelper;

    public DynamicDiscoveryUtil(DomibusPropertyProvider domibusPropertyProvider, SecurityProfileProvider securityProfileProvider, DomainContextProviderImpl domainContextProviderImpl, SecurityProfileHelper securityProfileHelper) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.securityProfileProvider = securityProfileProvider;
        this.domainContextProviderImpl = domainContextProviderImpl;
        this.securityProfileHelper = securityProfileHelper;
    }

    /**
     * Return trimmed Domibus property value
     *
     * @param propertyName Domibus property name
     * @return value for the given Domibus property name
     */
    public String getTrimmedDomibusProperty(String propertyName) {
        return trim(domibusPropertyProvider.getProperty(propertyName));
    }

    /**
     * Returns list of the Transport Profile configured for security profiles in the order of their priority.
     * If security profiles are disabled, it returns the default transport profile.
     *
     * @return the list of Transport Profiles in order
     */
    public List<String> getAvailableTransportProfileForHighestRankingSecurityProfile() {
        final Domain currentDomain = domainContextProviderImpl.getCurrentDomain();

        //get the list of security profile configurations ordered by priority
        List<SecurityProfileConfiguration> securityProfileConfigurations = securityProfileProvider.getSecurityProfileConfigurations(currentDomain);

        // return the available transport profiles
        return securityProfileConfigurations.stream()
                .map(SecurityProfileConfiguration::getTransportProfile)
                .collect(Collectors.toList());
    }
}
