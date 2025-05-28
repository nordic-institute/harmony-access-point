package eu.domibus.core.pmode;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.common.ErrorCode;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
public class PModeMatchingException extends DomibusCoreException {
    private final ErrorCode.EbMS3ErrorCode ebMS3ErrorCode;

    public PModeMatchingException(ErrorCode.EbMS3ErrorCode ebMS3ErrorCode, String message) {
        super(DomibusCoreErrorCode.DOM_003, message);
        this.ebMS3ErrorCode = ebMS3ErrorCode;
    }

    public ErrorCode.EbMS3ErrorCode getEbMS3ErrorCode() {
        return ebMS3ErrorCode;
    }
}
