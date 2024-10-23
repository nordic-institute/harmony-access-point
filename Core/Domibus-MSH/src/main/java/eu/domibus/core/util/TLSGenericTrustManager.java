package eu.domibus.core.util;

import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.AbstractTLSTrustManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * @author idragusa, Ionut Breaz
 * @since 4.1.1
 * <p>
 * X509TrustManager with the TLS Generic Truststore configured in Domibus and optionally the cacerts </p>
 * Use this for all https requests that do not involve communication between access points
 */
@Service
public class TLSGenericTrustManager extends AbstractTLSTrustManager {

    @Autowired
    public TLSGenericTrustManager(TLSGenericCertificateManager tlsGenericCertificateManager, DomibusPropertyProvider domibusPropertyProvider) {
        this.cacertsEnabledSupplier = () -> Boolean.TRUE.equals(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DOWNLOAD_CACERTS_ENABLED));
        this.tlsTrustStoreSupplier = () -> tlsGenericCertificateManager.getTLSGenericTruststore();
        this.tlsTruststoreType = "Generic";
    }
}
