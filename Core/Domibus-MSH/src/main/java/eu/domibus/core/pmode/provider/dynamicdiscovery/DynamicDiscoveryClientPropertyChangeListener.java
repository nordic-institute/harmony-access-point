package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Handles the change of dynamic discovery client properties
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
@Service
public class DynamicDiscoveryClientPropertyChangeListener implements DomibusPropertyChangeListener {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryClientPropertyChangeListener.class);

    private PModeProvider pModeProvider;

    public DynamicDiscoveryClientPropertyChangeListener(PModeProvider pModeProvider) {
        this.pModeProvider = pModeProvider;
    }

    @Override
    public boolean handlesProperty(String propertyName) {
        return StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_PEPPOLCLIENT_REGEX_CERTIFICATE_SUBJECT_VALIDATION)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_OASISCLIENT_REGEX_CERTIFICATE_SUBJECT_VALIDATION)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_CERTIFICATE_POLICY_OID_VALIDATION)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_SMP_URL)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_SMLZONE)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_DNS_LOOKUP_TYPES)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_REDIRECTION_ENABLED)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_SMP_MTLS_ACTIVE)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_SMP_MTLS_PRIVATE_CERTIFICATE_ALIAS)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_SMP_MTLS_PRIVATE_CERTIFICATE_PASSWORD)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_ACTIVE)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_CLIENT_ID)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_SCOPE)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_SERVER_URL)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_JWT_AUTHORIZATION_MTLS_ACTIVE)
                || StringUtils.equalsIgnoreCase(propertyName, DOMIBUS_DYNAMICDISCOVERY_CLIENT_WILDCARD_DOCUMENT_SCHEMES)
                ;
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        LOG.info("Dynamic Discovery Client property [{}] changed to [{}]", propertyName, propertyValue);
        pModeProvider.propertyValueChanged(domainCode, propertyName, propertyValue);
    }
}
