package eu.domibus.ext.delegate.services.cxf;

import eu.domibus.api.crypto.TLSGenericTrustManager;
import eu.domibus.ext.services.TLSGenericReaderExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;

/**
 * Delegate class allowing Domibus extension/plugin to use TLS Generic configuration of Domibus for the current domain.
 *
 * @author Breaz Ionut
 * @since 5.2
 *
 */
@Service
public class TLSGenericReaderDelegate implements TLSGenericReaderExtService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSGenericReaderDelegate.class);

    public static final String DEFAULT_SSL_PROTOCOL = "TLSv1.2";

    protected TLSGenericTrustManager tlsGenericTrustManager;

    public TLSGenericReaderDelegate(TLSGenericTrustManager tlsGenericTrustManager) {
        this.tlsGenericTrustManager = tlsGenericTrustManager;
    }

    @Override
    public SSLContext getTLSGeneticSSLContext() throws NoSuchAlgorithmException, KeyManagementException {
        SSLContext sslContext;

        try {
            sslContext = SSLContext.getInstance(DEFAULT_SSL_PROTOCOL);
            sslContext.init(null, new TrustManager[]{tlsGenericTrustManager}, null);
            return sslContext;
        } catch (NoSuchAlgorithmException | KeyManagementException exc) {
            LOG.warn("Could not instantiate sslContext", exc);
            throw exc;
        }
    }
}
