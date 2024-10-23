package eu.domibus.core.util;

import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.AbstractTLSTrustManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.security.KeyStore;

/**
 * @author Ionut Breaz
 * @since 5.2
 * <p>
 * X509TrustManager with the TLS Msh Truststore configured in Domibus and optionally the cacerts </p>
 * Use this for all https requests that involve communication between access points
 */

@Service
public class TLSMshTrustManager extends AbstractTLSTrustManager {

    private final TLSMshCertificateManager tlsMshCertificateManager;
    private final DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    public TLSMshTrustManager(@Lazy TLSMshCertificateManager tlsMshCertificateManager,
                              DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.tlsMshCertificateManager = tlsMshCertificateManager;
        this.tlsTruststoreType = "Msh";
    }

    @Override
    protected boolean shouldUseCacerts() {
        // TODO IB split this property into 2 properties
        return Boolean.TRUE.equals(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DOWNLOAD_CACERTS_ENABLED));
    }

    @Override
    protected KeyStore getTrustStore() {
        return tlsMshCertificateManager.getTrustStore();
    }
}
