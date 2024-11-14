package eu.domibus.core.crypto;

import eu.domibus.api.crypto.TLSGenericSSLContext;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;

/**
 * @author Ionut Breaz
 * @since 5.2
 */

@Service
public class TLSGenericSSLContextImpl implements TLSGenericSSLContext {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSGenericSSLContextImpl.class);
    private final TLSGenericTrustManager tlsGenericTrustManager;
    public static final String DEFAULT_SSL_PROTOCOL = "TLSv1.2";

    public TLSGenericSSLContextImpl(TLSGenericTrustManager tlsGenericTrustManager) {
        this.tlsGenericTrustManager = tlsGenericTrustManager;
    }

    @Override
    public SSLContext getNewTLSGeneticSSLContext() throws NoSuchAlgorithmException, KeyManagementException {
        return getNewTLSGeneticSSLContext(DEFAULT_SSL_PROTOCOL);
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
