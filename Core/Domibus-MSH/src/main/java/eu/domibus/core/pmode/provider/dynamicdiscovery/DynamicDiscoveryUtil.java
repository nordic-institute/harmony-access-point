package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILE_ORDER;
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

    protected static final Map<SecurityProfile, String> SECURITY_PROFILE_TRANSPORT_PROFILE_MAP = new HashMap<>();

    static {
        SECURITY_PROFILE_TRANSPORT_PROFILE_MAP.put(SecurityProfile.RSA, "bdxr-transport-ebms3-as4-v1p0");
        SECURITY_PROFILE_TRANSPORT_PROFILE_MAP.put(SecurityProfile.ECC, "bdxr-transport-ebms3-as4-EC-sample");
    }

    private final DomibusPropertyProvider domibusPropertyProvider;

    public DynamicDiscoveryUtil(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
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
     * Returns a list of Security Profile names in the priority order specified in the properties file
     *
     * @return a list of ordered Security Profile names
     */
    public List<SecurityProfile> getSecurityProfilesPriorityList() {
        List<String> profilesList = domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_SECURITY_PROFILE_ORDER);

        if (profilesList.isEmpty()) {
            LOG.debug("The property [{}] was not specified in the properties file", DOMIBUS_SECURITY_PROFILE_ORDER);
            return null;
        }

        return profilesList.stream()
                .map(SecurityProfile::valueOf)
                .collect(Collectors.toList());
    }

    /**
     * Returns the available Transport Profile matching the highest ranking priority Security Profile.
     * The Security Profiles priority list is defined in the properties file.
     * If the priority list is not defined the transport profile value defined in the property file will be read.
     *
     * @return the available Transport Profile matching the highest ranking priority Security Profile
     */
    public String getAvailableTransportProfileForHighestRankingSecurityProfile() {
        List<SecurityProfile> securityProfilesPriorities = getSecurityProfilesPriorityList();
        if (securityProfilesPriorities == null) {
            return getTrimmedDomibusProperty(DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4);
        }

        //find the Security Profile with the highest priority ranking that matches an available Transport Profile
        return securityProfilesPriorities.stream()
                .map(SECURITY_PROFILE_TRANSPORT_PROFILE_MAP::get)
                .findFirst()
                .orElse(null);
    }
}
