package eu.domibus.configuration.api;

public class DomibusConfigurationProviderException extends RuntimeException {


    public DomibusConfigurationProviderException() {
    }

    public DomibusConfigurationProviderException(String message) {
        super(message);
    }

    public DomibusConfigurationProviderException(String message, Throwable cause) {
        super(message, cause);
    }

    public DomibusConfigurationProviderException(Throwable cause) {
        super(cause);
    }

    public DomibusConfigurationProviderException(String message, Throwable cause, boolean enableSuppression, boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
    }
}
