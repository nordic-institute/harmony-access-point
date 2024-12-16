package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected final SecurityProfileService securityProfileService;

    public DynamicDiscoveryUtil(DomibusPropertyProvider domibusPropertyProvider, SecurityProfileService securityProfileService) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.securityProfileService = securityProfileService;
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
     * @param transportProfiles list of available transport profiles that are received from the SMP endpoint
     * @param securityProfileTransportProfileMap mapping between Security Profiles and Transport Profiles
     * @return the available Transport Profile matching the highest ranking priority Security Profile
     */
    public String getAvailableTransportProfileForHighestRankingSecurityProfile(List<String> transportProfiles,
                                                                               Map<SecurityProfile, String> securityProfileTransportProfileMap) {
        List<SecurityProfile> securityProfilesPriorities = securityProfileService.getSecurityProfilesPriorityList();
        if (securityProfilesPriorities == null) {
            return getTrimmedDomibusProperty(DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4);
        }

        //find the Security Profile with the highest priority ranking that matches an available Transport Profile
        SecurityProfile matchingSecurityProfile = securityProfilesPriorities.stream()
                .filter(securityProfile -> transportProfiles.contains(getTransportProfileMatchingSecurityProfile(securityProfile, transportProfiles, securityProfileTransportProfileMap)))
                .findFirst()
                .orElse(null);

        return securityProfileTransportProfileMap.get(matchingSecurityProfile);
    }

    /**
     * Returns the Transport Profile matching a specific Security Profile according to the SECURITY_PROFILE_TRANSPORT_PROFILE_MAP
     * If no match is found it returns null.
     *
     * @param securityProfile the Security Profile for which the matching Transport Profile is retrieved
     * @param transportProfiles list of available transport profiles returned by SMP
     * @param securityProfileTransportProfileMap mapping between Security Profiles and Transport Profiles
     *
     * @return the matching Security Profile
     */
    public String getTransportProfileMatchingSecurityProfile(SecurityProfile securityProfile,
                                                             List<String> transportProfiles,
                                                             Map<SecurityProfile, String> securityProfileTransportProfileMap) {
        return transportProfiles.stream()
                .filter(transportProfile -> securityProfileTransportProfileMap.get(securityProfile).equalsIgnoreCase(transportProfile))
                .findFirst()
                .orElse(null);
    }

    /**
     * Returns the list of Transport Profiles that are extracted from the Processes list
     *
     * @return a list of available Transport Profiles
     */
    public List<String> retrieveTransportProfilesFromProcesses(List<SMPEndpoint> processes) {
        List<String> transportProfiles = new ArrayList<>();
        processes.stream().forEach(
                process -> transportProfiles.add(process.getTransportProfile().getIdentifier())
        );

        return transportProfiles;
    }

}
