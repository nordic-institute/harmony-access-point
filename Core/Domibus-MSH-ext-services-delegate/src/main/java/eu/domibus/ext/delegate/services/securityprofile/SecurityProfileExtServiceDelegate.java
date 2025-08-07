package eu.domibus.ext.delegate.services.securityprofile;

import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.ext.delegate.mapper.DomibusExtMapper;
import eu.domibus.ext.domain.SecurityProfileConfigurationDTO;
import eu.domibus.ext.services.SecurityProfileExtService;
import org.springframework.stereotype.Service;

/**
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
@Service
public class SecurityProfileExtServiceDelegate implements SecurityProfileExtService {

    protected SecurityProfileProvider securityProfileProvider;
    protected DomibusExtMapper domibusExtMapper;

    public SecurityProfileExtServiceDelegate(SecurityProfileProvider securityProfileProvider, DomibusExtMapper domibusExtMapper) {
        this.securityProfileProvider = securityProfileProvider;
        this.domibusExtMapper = domibusExtMapper;
    }

    @Override
    public SecurityProfileConfigurationDTO getSecurityProfileConfiguration(String securityProfileCode) {
        final SecurityProfileConfiguration securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfiguration(securityProfileCode);
        return domibusExtMapper.securityProfileConfigurationDTO(securityProfileConfiguration);
    }
}
