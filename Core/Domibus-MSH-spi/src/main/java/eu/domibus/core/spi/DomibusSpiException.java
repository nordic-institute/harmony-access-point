package eu.domibus.core.spi;

public class DomibusSpiException extends RuntimeException {
    public DomibusSpiException() {
    }

    public DomibusSpiException(String message) {
        super(message);
    }

    public DomibusSpiException(String message, Throwable cause) {
        super(message, cause);
    }

    public DomibusSpiException(Throwable cause) {
        super(cause);
    }

    public DomibusSpiException(String message, Throwable cause, boolean enableSuppression, boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
    }
}
