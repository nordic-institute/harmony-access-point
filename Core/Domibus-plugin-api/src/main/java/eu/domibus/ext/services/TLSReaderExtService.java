package eu.domibus.ext.services;

import javax.net.ssl.SSLContext;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;

/**
 * Interface allowing Domibus extension/plugin to use TLS configuration of Domibus.
 *
 * @author François Gautier
 * @since 5.0
 * @deprecated since 5.2: use TLSGenericReaderExtService
 */
@Deprecated
public interface TLSReaderExtService {

    /**
     * Returns a new {@link SSLContext} that uses the TLS Generic truststore from Domibus for the current domain.
     */
    SSLContext getTLSGenericSSLContext() throws NoSuchAlgorithmException, KeyManagementException;

    KeyStore getTLSGenericTruststore();

    boolean useCacertsWithTLSGenericTruststore();
}
