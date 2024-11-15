package eu.domibus.core.crypto;

import eu.domibus.api.crypto.TLSGenericSSLContext;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_SECURE_SOCKET_PROTOCOL;

/**
 * @author Ionut Breaz
 * @since 5.2
 */

@Service
public class TLSGenericSSLContextImpl implements TLSGenericSSLContext {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSGenericSSLContextImpl.class);
    private final TLSGenericTrustManager tlsGenericTrustManager;
    private final DomibusPropertyProvider domibusPropertyProvider;

    public TLSGenericSSLContextImpl(TLSGenericTrustManager tlsGenericTrustManager,
                                    DomibusPropertyProvider domibusPropertyProvider) {
        this.tlsGenericTrustManager = tlsGenericTrustManager;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    // TODO IB How can I use the list of supported TLS protocols here
    @Override
    public SSLContext getNewTLSGeneticSSLContext() throws NoSuchAlgorithmException, KeyManagementException {
        String sslProtocol = domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TLS_GENERIC_SECURE_SOCKET_PROTOCOL);
        return getNewTLSGeneticSSLContext(sslProtocol);
    }

    @Override
    public SSLContext getNewTLSGeneticSSLContext(String sslProtocol) throws NoSuchAlgorithmException, KeyManagementException {
        try {
            SSLContext sslContext = SSLContext.getInstance(sslProtocol);
            sslContext.init(null, new TrustManager[]{tlsGenericTrustManager}, null);
            return sslContext;
        } catch (NoSuchAlgorithmException | KeyManagementException exc) {
            LOG.warn("Could not instantiate sslContext", exc);
            throw exc;
        }
    }
}
