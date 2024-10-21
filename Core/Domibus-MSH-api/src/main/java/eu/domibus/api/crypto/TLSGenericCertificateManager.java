package eu.domibus.api.crypto;

import java.security.KeyStore;

/**
 * This should be used only for https requests that do not involve communication between access points
 *
 * @author Ionut Breaz
 * @since 5.2
 */
public interface TLSGenericCertificateManager {
    KeyStore getTLSGenericTruststore();
}
