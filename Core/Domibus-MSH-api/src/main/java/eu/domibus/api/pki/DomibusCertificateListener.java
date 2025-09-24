package eu.domibus.api.pki;

import eu.domibus.api.multitenancy.Domain;

/**
 * Listener interface for Domibus certificate changes.
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
public interface DomibusCertificateListener {

    /**
     * Called when the truststore has changed.
     */
    void onDomibusTrustStoreChanged(Domain domain);
}
