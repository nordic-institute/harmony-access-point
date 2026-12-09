package eu.domibus.ext.delegate.services.cxf;

import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.crypto.TLSGenericSSLContext;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.ext.services.TLSReaderExtService;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;

/**
 * Delegate class allowing Domibus extension/plugin to use TLS configuration of Domibus.
 *
 * @author François Gautier
 * @since 5.0
 * @deprecated since 5.2: use TLSGenericReaderDelegate
 */
@Service
@Deprecated
public class TLSReaderDelegate implements TLSReaderExtService {

    protected TLSGenericSSLContext tlsGenericSSLContext;
    protected TLSGenericCertificateManager tlsGenericCertificateManager;
    protected DomibusPropertyProvider domibusPropertyProvider;

    public TLSReaderDelegate(TLSGenericSSLContext tlsGenericSSLContext,
                                    TLSGenericCertificateManager tlsGenericCertificateManager,
                                    DomibusPropertyProvider domibusPropertyProvider) {
        this.tlsGenericSSLContext = tlsGenericSSLContext;
        this.tlsGenericCertificateManager = tlsGenericCertificateManager;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Override
    public SSLContext getTLSGenericSSLContext() throws NoSuchAlgorithmException, KeyManagementException {
        return tlsGenericSSLContext.getNewTLSGenericSSLContext();
    }

    @Override
    public KeyStore getTLSGenericTruststore() {
        return tlsGenericCertificateManager.getTLSGenericTruststore();
    }

    @Override
    public boolean useCacertsWithTLSGenericTruststore() {
        return Boolean.TRUE.equals(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_USE_CACERTS));
    }
}
