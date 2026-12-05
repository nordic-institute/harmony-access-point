package eu.domibus.core.spi.payload;

import eu.domibus.core.spi.DomibusSpiException;

/**
 *
 */
public class DomibusPayloadSpiException extends DomibusSpiException {


    public DomibusPayloadSpiException() {
    }

    public DomibusPayloadSpiException(String message) {
        super(message);
    }

    public DomibusPayloadSpiException(String message, Throwable cause) {
        super(message, cause);
    }

    public DomibusPayloadSpiException(Throwable cause) {
        super(cause);
    }
}
