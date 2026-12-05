package eu.domibus.core.pmode;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import org.apache.commons.lang3.exception.ExceptionUtils;

/**
 * The start could not re-establish a coherent PMode configuration: the PMode file failed after its
 * upload had begun writing, and the committed configuration could not be reloaded afterwards. A
 * node in that state would serve a configuration nobody can account for, so it refuses to start.
 *
 * <p>A marker the bootstrap handlers recognise through {@link #isPresentIn}, as
 * HarmonyEncryptionKeyException is.
 */
public class HarmonyPModeRecoveryException extends DomibusCoreException {

    public HarmonyPModeRecoveryException(String message, Throwable cause) {
        super(DomibusCoreErrorCode.DOM_001, message, cause);
    }

    /**
     * Whether this failure is anywhere in the chain, walked whole as HarmonyEncryptionKeyException
     * does.
     */
    public static boolean isPresentIn(Throwable failure) {
        return ExceptionUtils.indexOfType(failure, HarmonyPModeRecoveryException.class) != -1;
    }
}
