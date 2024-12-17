package eu.domibus.api.pki;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;

import java.util.List;

public interface SecurityProfileProvider {

    SecurityProfileConfiguration getSecurityProfileConfigurationWithRSAAsDefault(Domain domain, String securityProfileCode);

    List<SecurityProfile> getSecurityProfilesPriorityList(Domain domain);

    SecurityProfile getSecurityProfileWithHighestPriority(Domain domain);

    List<SecurityProfile> getDefinedSecurityProfiles(Domain currentDomain);
}
