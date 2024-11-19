package eu.domibus.ext.delegate.services.cxf;

import eu.domibus.api.crypto.TLSGenericSSLContext;
import eu.domibus.ext.services.TLSGenericReaderExtService;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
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

    protected TLSGenericSSLContext tlsGenericSSLContext;

    public TLSGenericReaderDelegate(TLSGenericSSLContext tlsGenericSSLContext) {
        this.tlsGenericSSLContext = tlsGenericSSLContext;
    }

    @Override
    public SSLContext getTLSGenericSSLContext() throws NoSuchAlgorithmException, KeyManagementException {
        return tlsGenericSSLContext.getNewTLSGenericSSLContext();
    }
}
