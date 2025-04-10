package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.multitenancy.DomainContextProviderImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4;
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
     * Returns the available Transport Profile matching the highest ranking priority Security Profile.
     * The Security Profiles priority list is defined in the properties file.
     * If the priority list is not defined the transport profile value defined in the property file will be read.
     *
     * @return the available Transport Profiles in order
     */
    public List<String> getAvailableTransportProfileForHighestRankingSecurityProfile() {
        final Domain currentDomain = domainContextProviderImpl.getCurrentDomain();

        if (securityProfileHelper.areSecurityProfilesDisabled()) {
            final String defaultTransportProfile = DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4;
            LOG.debug("No security profiles priorities found for domain [{}]. Returning the default transport profile [{}]", currentDomain, defaultTransportProfile);
            return List.of(getTrimmedDomibusProperty(defaultTransportProfile));
        }

        List<SecurityProfile> securityProfilesPriorities = securityProfileProvider.getSecurityProfilesPriorityList(currentDomain);

        // return the available security profiles which are already sorted by priority
        return securityProfilesPriorities.stream()
                .map(securityProfile -> {
                            final String securityProfileTransportProfilePropertyName = securityProfileHelper.getSecurityProfilePropertyName(securityProfile.getCode(), "transportProfile");
                            return getTrimmedDomibusProperty(securityProfileTransportProfilePropertyName);
                })
                .collect(Collectors.toList());
    }
}
