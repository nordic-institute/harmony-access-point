package eu.domibus.core.certificate.revocation;

/**
 * Created by Cosmin Baciu on 06-Jul-16.
 */
public class DomibusCertificateRevocationCheckException extends RuntimeException {

    public DomibusCertificateRevocationCheckException() {
    }

    public DomibusCertificateRevocationCheckException(String message) {
        super(message);
    }

    public DomibusCertificateRevocationCheckException(String message, Throwable cause) {
        super(message, cause);
    }

    public DomibusCertificateRevocationCheckException(Throwable cause) {
        super(cause);
    }

    public DomibusCertificateRevocationCheckException(String message, Throwable cause, boolean enableSuppression, boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
    }
}
