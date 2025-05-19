package eu.domibus.core.certificate.revocation;

/**
 * @author G. Maier
 * @since 5.2
 */
public enum OnRevocationCheckErrorBehavior {
    ACCEPT(true), REJECT(false);
    private final boolean shouldAcceptCertificate;

    OnRevocationCheckErrorBehavior(final boolean shouldAcceptCertificate) {
        this.shouldAcceptCertificate = shouldAcceptCertificate;
    }

    public boolean shouldAcceptCertificate() {
        return shouldAcceptCertificate;
    }
}
