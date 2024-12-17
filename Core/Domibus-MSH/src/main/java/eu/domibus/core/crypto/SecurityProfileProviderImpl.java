package eu.domibus.core.crypto;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class SecurityProfileProviderImpl implements SecurityProfileProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SecurityProfileProviderImpl.class);

    protected volatile Map<Domain, DomainSecurityProfileProvider> domainSecurityProfileProviderMap = new HashMap<>();

    @Autowired
    DomainSecurityProfileProviderFactory domainSecurityProfileProviderFactory;

    public DomainSecurityProfileProvider getDomainSecurityProfileProvider(Domain domain) {
        LOG.debug("Get domain SecurityProfileProviderMap for domain [{}]", domain);
        if (domainSecurityProfileProviderMap.get(domain) == null) {
            synchronized (domainSecurityProfileProviderMap) {
                if (domainSecurityProfileProviderMap.get(domain) == null) { //NOSONAR: double-check locking
                    LOG.debug("Creating domain SecurityProfileProvider for domain [{}]", domain);
                    DomainSecurityProfileProvider domainCertificateProvider = domainSecurityProfileProviderFactory.domainSecurityProfileProvider(domain);
                    domainSecurityProfileProviderMap.put(domain, domainCertificateProvider);
                }
            }
        }
        return domainSecurityProfileProviderMap.get(domain);
    }

    @Override
    public SecurityProfileConfiguration getSecurityProfileConfigurationWithRSAAsDefault(Domain domain, String securityProfileCode) throws PModeException {
        final DomainSecurityProfileProvider securityProfileProvider = getDomainSecurityProfileProvider(domain);
        return securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(securityProfileCode);
    }

    @Override
    public List<SecurityProfile> getSecurityProfilesPriorityList(Domain domain) {
        final DomainSecurityProfileProvider securityProfileProvider = getDomainSecurityProfileProvider(domain);
        return securityProfileProvider.getSecurityProfilesPriorityList();
    }

    @Override
    public SecurityProfile getSecurityProfileWithHighestPriority(Domain domain) {
        final DomainSecurityProfileProvider securityProfileProvider = getDomainSecurityProfileProvider(domain);
        final List<SecurityProfile> securityProfilesPriorityList = securityProfileProvider.getSecurityProfilesPriorityList();
        if(CollectionUtils.isEmpty(securityProfilesPriorityList)) {
            return null;
        }
        //the list is already sorted by priority
        return securityProfilesPriorityList.get(0);
    }

    @Override
    public List<SecurityProfile> getDefinedSecurityProfiles(Domain currentDomain) {
        final DomainSecurityProfileProvider securityProfileProvider = getDomainSecurityProfileProvider(currentDomain);
        return securityProfileProvider.getSecurityProfilesPriorityList();
    }

    public SecurityProfile getSecurityProfileByName(Domain currentDomain, String securityProfileValue) {
        final DomainSecurityProfileProvider securityProfileProvider = getDomainSecurityProfileProvider(currentDomain);
        return securityProfileProvider.getSecurityProfileByName(securityProfileValue);
    }
}
