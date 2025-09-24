package eu.domibus.api.crypto;

import eu.domibus.api.multitenancy.Domain;

/**
 * Listener interface for TLS MSH certificate changes.
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
public interface TlsMshCertificateListener {

    /**
     * Called when the TLS MSH truststore has changed.
     */
    void onTlsMshTrustStoreChanged(Domain domain);

    /**
     * Called when the TLS MSH keystore has changed.
     */
    void onTlsMshKeyStoreChanged(Domain domain);
}
