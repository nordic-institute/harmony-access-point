package eu.domibus.ext.services;

import eu.domibus.ext.domain.SecurityProfileConfigurationDTO;

/**
 * Service responsible for managing the security profiles
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
public interface SecurityProfileExtService {


    SecurityProfileConfigurationDTO getSecurityProfileConfiguration(String securityProfileCode);
}
