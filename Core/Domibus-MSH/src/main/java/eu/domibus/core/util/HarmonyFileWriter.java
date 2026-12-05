package eu.domibus.core.util;

import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * The one place a file this platform owns is written. A write lands a temporary file in the
 * destination's own directory, sets the mode before any content exists in it, and renames it into
 * place, so a reader sharing the directory always sees either the previous file or the complete
 * new one, and never sees a moment where the content is readable under a wider mode than it
 * settles under. A failure to remove the temporary file never replaces the write failure that
 * caused it.
 *
 * <p>Every write publishes the complete content or refuses: nothing here writes into an existing
 * file. Two refusals belong to the delivery rather than to the write. A destination that is
 * itself a mounted single file cannot be renamed onto, because the mount point is what the rename
 * would have to unlink, and a read-only delivery cannot be written at all. Both are raised as
 * {@link HarmonyImmutableDeliveryException}, which names the delivery shape instead of leaving an
 * errno to travel as a platform failure, so the console answers a store it cannot replace whole
 * by naming the delivery.
 *
 * <p>{@link #writeNew} is the second method and the only one that refuses an occupied name instead
 * of replacing it, for a caller settling material where there is none. Its exclusion comes from the
 * arbitration that caller holds over the destination and not from the rename, which replaces on
 * this platform even without the option that says so, so it excludes the writers sharing that
 * arbitration and makes no promise about an editor outside it.
 */
public final class HarmonyFileWriter {

    /** The mode a store settles under: the service reads it, nobody else does. */
    public static final String SERVICE_GROUP_READABLE = "rw-r-----";

    /** The mode of a file only its owner may read or write. */
    public static final String OWNER_ONLY = "rw-------";

    private static final String TEMPORARY_SUFFIX = ".tmp";

    private HarmonyFileWriter() {
    }

    /**
     * Writes the content so the destination holds either its previous state or the complete new
     * one, whatever interrupts it.
     *
     * @throws HarmonyImmutableDeliveryException when the delivery cannot take the write at all
     */
    public static void writeAtomically(Path destination, byte[] content, String posixMode) throws IOException {
        replaceThroughTemporaryFile(destination, content, posixMode);
    }

    /**
     * Writes the content at a destination that holds nothing, refusing one that is already taken
     * rather than replacing it: a creation has no previous content to give way.
     *
     * <p>The caller holds the arbitration over that destination from the moment it observed the
     * absence until this returns. What is refused here is a name taken by a writer sharing that
     * arbitration, and a name taken by an editor outside it is outside the contract.
     *
     * @throws FileAlreadyExistsException when the destination name is already taken
     * @throws HarmonyImmutableDeliveryException when the delivery cannot take the write at all
     */
    public static void writeNew(Path destination, byte[] content, String posixMode) throws IOException {
        stageThenPublish(destination, content, posixMode, HarmonyFileWriter::createWithStaged);
    }

    private static void replaceThroughTemporaryFile(Path destination, byte[] content, String posixMode)
            throws IOException {
        stageThenPublish(destination, content, posixMode, HarmonyFileWriter::replaceWithStaged);
    }

    /**
     * The staging every method shares: the content lands complete in a temporary file beside the
     * destination, under its final mode before a byte exists in it, and only then does the given
     * publication carry it to its name. The temporary file is removed on every failing path,
     * including the one that ends in a refusal, so nothing is left beside the destination for a
     * later run to find.
     */
    private static void stageThenPublish(Path destination, byte[] content, String posixMode,
                                         Publication publication) throws IOException {
        Path directory = destination.toAbsolutePath().getParent();
        try {
            Files.createDirectories(directory);
            Path temp = Files.createTempFile(directory, destination.getFileName().toString(), TEMPORARY_SUFFIX);
            try {
                Files.setPosixFilePermissions(temp, PosixFilePermissions.fromString(posixMode));
                Files.write(temp, content);
                publication.publish(temp, destination);
            } catch (IOException | RuntimeException writeFailure) {
                deleteSuppressingCleanupFailure(temp, writeFailure);
                throw writeFailure;
            }
        } catch (FileSystemException fileSystemFailure) {
            // A read-only delivery fails at whichever step reaches the medium first: a read-only
            // directory stops the temporary file from being created, long before any rename.
            if (HarmonyDeliveryDiagnosis.readOnlyDelivery(fileSystemFailure)) {
                throw new HarmonyImmutableDeliveryException(
                        destination, DeliveryShape.READ_ONLY_DELIVERY, fileSystemFailure);
            }
            throw fileSystemFailure;
        }
    }

    /** How a staged file reaches its name, which is all the methods differ in. */
    @FunctionalInterface
    private interface Publication {

        void publish(Path staged, Path destination) throws IOException;
    }

    /**
     * The only rename in this class. Whatever the destination holds gives way to the staged file,
     * which is what makes this a replacement.
     */
    private static void replaceWithStaged(Path staged, Path destination) throws IOException {
        try {
            Files.move(staged, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (FileSystemException renameFailure) {
            if (Files.exists(destination) && HarmonyDeliveryDiagnosis.diagnoseMountPoint(destination)) {
                throw new HarmonyImmutableDeliveryException(
                        destination, DeliveryShape.SINGLE_FILE_MOUNT, renameFailure);
            }
            throw renameFailure;
        }
    }

    /**
     * The same rename behind a refusal, so an occupied name stops the publication before it reaches
     * the medium. The refusal is what the caller's arbitration is worth.
     */
    private static void createWithStaged(Path staged, Path destination) throws IOException {
        if (destinationTaken(destination)) {
            throw new FileAlreadyExistsException(destination.toString());
        }
        replaceWithStaged(staged, destination);
    }

    /**
     * Whether the name is taken, answered without following a final symbolic link, so a link whose
     * referent is gone still counts as taken: the name is occupied and a creation has no right to
     * it. A name that cannot be inspected stops the publication instead of reading as free.
     */
    public static boolean destinationTaken(Path destination) throws IOException {
        try {
            Files.readAttributes(destination, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return true;
        } catch (NoSuchFileException free) {
            return false;
        }
    }

    /** A failure to remove the temporary file never replaces the write failure that caused it. */
    private static void deleteSuppressingCleanupFailure(Path temp, Throwable writeFailure) {
        try {
            Files.deleteIfExists(temp);
        } catch (IOException cleanupFailure) {
            writeFailure.addSuppressed(cleanupFailure);
        }
    }

}
