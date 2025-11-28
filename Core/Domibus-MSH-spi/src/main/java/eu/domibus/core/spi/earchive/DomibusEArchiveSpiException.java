package eu.domibus.core.spi.earchive;

import eu.domibus.core.spi.DomibusSpiException;

/**
 *
 */
public class DomibusEArchiveSpiException extends DomibusSpiException {


    public DomibusEArchiveSpiException() {
    }

    public DomibusEArchiveSpiException(String message) {
        super(message);
    }

    public DomibusEArchiveSpiException(String message, Throwable cause) {
        super(message, cause);
    }

    public DomibusEArchiveSpiException(Throwable cause) {
        super(cause);
    }
}
