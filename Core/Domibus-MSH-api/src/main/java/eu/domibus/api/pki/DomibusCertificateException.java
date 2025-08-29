package eu.domibus.api.pki;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;

/**
 * Created by Cosmin Baciu on 06-Jul-16.
 */
public class DomibusCertificateException extends DomibusCoreException {

    public DomibusCertificateException(String message) {
        super(DomibusCoreErrorCode.DOM_005, message);
    }

    public DomibusCertificateException(String message, Throwable cause) {
        super(DomibusCoreErrorCode.DOM_005, message, cause);
    }

    public DomibusCertificateException(Throwable cause) {
        super(DomibusCoreErrorCode.DOM_005, cause.getMessage(), cause);
    }

    public DomibusCertificateException(DomibusCoreErrorCode dce, String message) {
        super(dce, message);
    }

    public DomibusCertificateException(DomibusCoreErrorCode dce, String message, Throwable cause) {
        super(dce, message, cause);
    }
}
