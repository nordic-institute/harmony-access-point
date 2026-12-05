package eu.domibus.core.property.encryption;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import org.apache.commons.lang3.exception.ExceptionUtils;

/**
 * The custody of the property-encryption key failed: its presence could not be determined, the
 * guard that decides whether a fresh key is safe could not be read, the arbitration could not be
 * taken, or the key could not be published.
 *
 * <p>It exists to be recognisable. The bootstrap path this failure travels is lined with handlers
 * that turn a failure into a warning and carry on, which is the right policy for the things they
 * were written for and the wrong one here: a node that goes on serving without a key it can decrypt
 * with answers requests it cannot honour, and one that generates a key over material encrypted
 * under another leaves those values unreadable forever. {@link #isPresentIn} is how each of those
 * handlers tells this failure apart from the ones it may absorb.
 */
public class HarmonyEncryptionKeyException extends DomibusCoreException {

    public HarmonyEncryptionKeyException(String message) {
        super(DomibusCoreErrorCode.DOM_001, message);
    }

    public HarmonyEncryptionKeyException(String message, Throwable cause) {
        super(DomibusCoreErrorCode.DOM_001, message, cause);
    }

    /**
     * Whether this failure is anywhere in the chain. The whole chain is walked rather than its
     * deepest link, because the layers between here and a handler wrap what they rethrow and the
     * deepest cause is as likely to be an I/O failure as the marker itself.
     */
    public static boolean isPresentIn(Throwable failure) {
        return ExceptionUtils.indexOfType(failure, HarmonyEncryptionKeyException.class) != -1;
    }
}
