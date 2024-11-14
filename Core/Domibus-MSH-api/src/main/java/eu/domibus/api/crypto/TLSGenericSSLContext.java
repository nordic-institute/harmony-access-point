package eu.domibus.api.crypto;

import javax.net.ssl.SSLContext;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;

/**
 * @author Ionut Breaz
 * @since 5.2
 */
public interface TLSGenericSSLContext {
    SSLContext getNewTLSGeneticSSLContext() throws NoSuchAlgorithmException, KeyManagementException;

    SSLContext getNewTLSGeneticSSLContext(String sslProtocol) throws NoSuchAlgorithmException, KeyManagementException;
}
