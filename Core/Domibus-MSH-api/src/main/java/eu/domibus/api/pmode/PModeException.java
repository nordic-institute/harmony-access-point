package eu.domibus.api.pmode;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
public class PModeException extends DomibusCoreException {
    String ebMS3ErrorCode;

    public PModeException(DomibusCoreErrorCode dce, String message) {
        super(dce, message);
    }

    public PModeException(DomibusCoreErrorCode dce, String message, Throwable cause) {
        super(dce, message, cause);
    }

    public PModeException(Throwable cause) {
        super(DomibusCoreErrorCode.DOM_001, cause.getMessage(), cause);
    }

    public PModeException(String ebMS3ErrorCode, String message) {
        super(DomibusCoreErrorCode.DOM_003, message);
        this.ebMS3ErrorCode = ebMS3ErrorCode;
    }

    public String getEbMS3ErrorCode() {
        return ebMS3ErrorCode;
    }
}
