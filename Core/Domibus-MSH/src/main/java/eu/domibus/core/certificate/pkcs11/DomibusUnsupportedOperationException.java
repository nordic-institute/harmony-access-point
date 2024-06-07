package eu.domibus.core.certificate.pkcs11;

/**
 * @author G. Maier
 * @since 5.2
 */
public class DomibusUnsupportedOperationException extends UnsupportedOperationException {
    public DomibusUnsupportedOperationException() {
    }

    public DomibusUnsupportedOperationException(String message) {
        super(message);
    }

    public DomibusUnsupportedOperationException(String message, Throwable cause) {
        super(message, cause);
    }

    public DomibusUnsupportedOperationException(Throwable cause) {
        super(cause);
    }
}
