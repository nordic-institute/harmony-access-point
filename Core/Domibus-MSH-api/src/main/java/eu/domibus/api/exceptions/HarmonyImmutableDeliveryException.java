package eu.domibus.api.exceptions;

import java.nio.file.Path;

/**
 * Refusal of a write the delivery medium cannot take. The operator chooses how a file arrives, and
 * that choice decides what the platform may do with it: a single file mounted onto its destination
 * cannot be replaced by a rename, because the mount point is what the rename would have to unlink,
 * and a read-only delivery cannot be written at all.
 *
 * <p>Deliberately not a {@link eu.domibus.api.crypto.CryptoException}. That family is answered as
 * the bad-request class, and it would also be swallowed by the wrappers between the persistence
 * layer and the controllers. This refusal belongs to the conflict class: the request is well
 * formed and what stands in its way is the deployment.
 *
 * <p>The message states the fact and names the path, which serves the logs and any client that
 * renders no message of its own. The structured fields are the source for the clients that do
 * render one, where the sentence an operator reads and the way out are composed, one mapping
 * helper per frontend.
 */
public class HarmonyImmutableDeliveryException extends DomibusCoreException {

    /** How the destination is delivered, which is what decides the refusal and its wording. */
    public enum DeliveryShape {

        /** A single file mounted onto the destination, which a rename cannot replace. */
        SINGLE_FILE_MOUNT,

        /** A delivery the filesystem refuses to write, the file itself or the directory holding it. */
        READ_ONLY_DELIVERY
    }

    private final String path;

    private final DeliveryShape deliveryShape;

    public HarmonyImmutableDeliveryException(Path destination, DeliveryShape deliveryShape, Throwable cause) {
        super(DomibusCoreErrorCode.DOM_001, refusalMessage(destination, deliveryShape), cause);
        this.path = destination.toString();
        this.deliveryShape = deliveryShape;
    }

    private static String refusalMessage(Path destination, DeliveryShape deliveryShape) {
        return switch (deliveryShape) {
            case SINGLE_FILE_MOUNT -> "Could not replace [" + destination
                    + "]: the destination is a single-file mount, which a rename cannot replace.";
            case READ_ONLY_DELIVERY -> "Could not write [" + destination
                    + "]: the destination is a read-only delivery.";
        };
    }

    public String getPath() {
        return path;
    }

    public DeliveryShape getDeliveryShape() {
        return deliveryShape;
    }

    /** The delivery diagnostic after the caller names the store whose write was refused. */
    public String logDescription() {
        return "is delivered at [" + path + "] as [" + deliveryShape + "]";
    }
}
