package eu.domibus.core.crypto;

import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Set;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_ALIAS;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD;

/**
 * Resets the TLS caches when a property they were built from changes and no other listener
 * covers it: the MSH client's key manager, built from the private key's alias and password, and
 * the generic truststore, loaded from its location, password and type. Without this a console
 * change of these five would serve the previous material until a restart. Each reset signals
 * the cluster through the manager's own route, so the peers reload as well.
 */
@Service
public class HarmonyTlsClientPropertyChangeListener implements DomibusPropertyChangeListener {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyTlsClientPropertyChangeListener.class);

    private static final Set<String> MSH_CLIENT_PROPERTIES = Set.of(
            DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD,
            DOMIBUS_SECURITY_TLS_PRIVATE_ALIAS);

    private static final Set<String> GENERIC_TRUSTSTORE_PROPERTIES = Set.of(
            DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION,
            DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD,
            DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE);

    private final TLSMshCertificateManager tlsMshCertificateManager;

    private final TLSGenericCertificateManager tlsGenericCertificateManager;

    public HarmonyTlsClientPropertyChangeListener(TLSMshCertificateManager tlsMshCertificateManager,
                                                  TLSGenericCertificateManager tlsGenericCertificateManager) {
        this.tlsMshCertificateManager = tlsMshCertificateManager;
        this.tlsGenericCertificateManager = tlsGenericCertificateManager;
    }

    @Override
    public boolean handlesProperty(String propertyName) {
        return isOneOf(MSH_CLIENT_PROPERTIES, propertyName) || isOneOf(GENERIC_TRUSTSTORE_PROPERTIES, propertyName);
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        if (isOneOf(MSH_CLIENT_PROPERTIES, propertyName)) {
            LOG.debug("Property [{}] value has changed: resetting the MSH TLS cache for the current domain.", propertyName);
            tlsMshCertificateManager.resetTLSTruststore();
            return;
        }
        LOG.debug("Property [{}] value has changed: resetting the generic TLS truststore for the current domain.", propertyName);
        tlsGenericCertificateManager.resetTLSTruststore();
    }

    private static boolean isOneOf(Set<String> properties, String propertyName) {
        return properties.stream().anyMatch(property -> property.equalsIgnoreCase(propertyName));
    }
}
