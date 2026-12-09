package eu.domibus.core.crypto;

import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.logging.DomibusLoggerFactory;
import org.slf4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Resets the TLS cache when the TLS truststore property changes
 */
@Service
public class TLSMshTruststorePropertyChangeListener implements DomibusPropertyChangeListener {

    private static final Logger LOG = DomibusLoggerFactory.getLogger(TLSMshTruststorePropertyChangeListener.class);

    private final TLSMshCertificateManager tlsMshCertificateManager;

    public TLSMshTruststorePropertyChangeListener(TLSMshCertificateManager tlsMshCertificateManager) {
        this.tlsMshCertificateManager = tlsMshCertificateManager;
    }

    @Override
    public boolean handlesProperty(String propertyName) {
        return DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_TYPE.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_CIPHER_SUITES_INCLUDED.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_CIPHER_SUITES_EXCLUDED.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_SECURE_SOCKET_PROTOCOL.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_DISABLE_CN_CHECK.equalsIgnoreCase(propertyName)

                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD.equalsIgnoreCase(propertyName)
                || DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_TYPE.equalsIgnoreCase(propertyName)
                ;
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        LOG.debug("Property [{}] value has changed: resetting TLS caches for current domain.", propertyName);

        tlsMshCertificateManager.resetTLSTruststore();
    }

}
