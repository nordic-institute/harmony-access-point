package eu.domibus.api.pki;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;

public interface SecurityProfileProvider {

    SecurityProfileConfiguration getSecurityProfileConfigurationWithRSAAsDefault(Domain domain, String securityProfileCode) throws PModeException;

    SecurityProfileConfiguration getSecurityProfileConfiguration(Domain domain, String securityProfileCode) throws SecurityProfileException;
}
