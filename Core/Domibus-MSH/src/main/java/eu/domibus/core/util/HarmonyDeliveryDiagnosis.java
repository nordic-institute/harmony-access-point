package eu.domibus.core.util;

import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;

/** The delivery shape a filesystem failure or the destination's mounted storage identifies. */
public final class HarmonyDeliveryDiagnosis {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyDeliveryDiagnosis.class);

    private static final String MOUNTINFO = "/proc/self/mountinfo";

    /** The mount point is the fifth field of a mountinfo line, counting from one. */
    private static final int MOUNT_POINT_FIELD = 5;

    private static final String READ_ONLY_FILESYSTEM = "Read-only file system";

    private HarmonyDeliveryDiagnosis() {
    }

    /**
     * Harmony pins the C.UTF-8 locale in the image and in the service unit, so the reason the
     * filesystem reports is this text and not a translation of it. The message is consulted too,
     * because the reason is only populated when the failure carries one.
     */
    public static boolean readOnlyDelivery(FileSystemException fileSystemFailure) {
        return contains(fileSystemFailure.getReason()) || contains(fileSystemFailure.getMessage());
    }

    private static boolean contains(String reported) {
        return reported != null && reported.contains(READ_ONLY_FILESYSTEM);
    }

    /**
     * Whether the destination is itself a mount point, which is what makes a rename onto it
     * impossible. The kernel answers this in a file that costs nothing to read, and the question
     * is only ever asked once a rename has already failed. A host that does not publish it leaves
     * the failure shape as the sole witness, and that shape has no other producer in practice, so
     * the answer is yes rather than an errno travelling on to the operator.
     */
    static boolean diagnoseMountPoint(Path destination) {
        Path mountinfo = Paths.get(MOUNTINFO);
        if (!Files.isReadable(mountinfo)) {
            return true;
        }
        try {
            return diagnoseMountPoint(destination, Files.readAllLines(mountinfo, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException diagnosisFailure) {
            LOG.debug("Could not read [{}] to tell whether [{}] is a mount point",
                    MOUNTINFO, destination, diagnosisFailure);
            return true;
        }
    }

    /**
     * What a complete replacement of this destination will meet, asked without writing anything:
     * the destination is a single file mounted on its own, which a rename cannot replace, or its
     * directory sits on read-only storage, or neither. The directory is resolved and the final
     * name kept, because the publication lands in that directory under that name and never
     * follows a final symbolic link. Empty means no known immutable shape, never that a write
     * will succeed, and a medium that cannot be inspected answers empty as well: unlike the
     * diagnosis after a failed rename, nothing has failed yet to stand as the witness.
     */
    public static Optional<DeliveryShape> deliveryShape(Path destination) {
        try {
            Path directory = destination.toAbsolutePath().getParent().toRealPath();
            List<String> mountinfoLines = Files.readAllLines(Paths.get(MOUNTINFO), StandardCharsets.UTF_8);
            return deliveryShape(directory.resolve(destination.getFileName()), mountinfoLines,
                    Files.getFileStore(directory).isReadOnly());
        } catch (IOException | RuntimeException uninspectable) {
            LOG.debug("Could not inspect how [{}] is delivered", destination, uninspectable);
            return Optional.empty();
        }
    }

    /** The classification from mount-table content and the directory's read-only state. */
    static Optional<DeliveryShape> deliveryShape(Path destination, List<String> mountinfoLines, boolean readOnlyDirectory) {
        if (diagnoseMountPoint(destination, mountinfoLines)) {
            return Optional.of(DeliveryShape.SINGLE_FILE_MOUNT);
        }
        if (readOnlyDirectory) {
            return Optional.of(DeliveryShape.READ_ONLY_DELIVERY);
        }
        return Optional.empty();
    }

    /** Whether the supplied mount-table content names the destination as a mount point. */
    static boolean diagnoseMountPoint(Path destination, List<String> mountinfoLines) {
        String absoluteDestination = destination.toAbsolutePath().normalize().toString();
        return mountinfoLines.stream()
                .map(HarmonyDeliveryDiagnosis::mountPointOf)
                .anyMatch(absoluteDestination::equals);
    }

    private static String mountPointOf(String mountinfoLine) {
        String[] fields = mountinfoLine.split(" ");
        return fields.length < MOUNT_POINT_FIELD ? "" : unescape(fields[MOUNT_POINT_FIELD - 1]);
    }

    /**
     * Undoes the octal escapes the kernel writes for the characters that would otherwise split a
     * field: space, tab, newline and the backslash itself. Decoding runs left to right in one
     * pass, so an escaped backslash never re-enters the decoder as the start of another escape.
     */
    private static String unescape(String field) {
        StringBuilder unescaped = new StringBuilder(field.length());
        for (int index = 0; index < field.length(); index++) {
            if (field.charAt(index) == '\\' && octalTripleAt(field, index + 1)) {
                unescaped.append((char) Integer.parseInt(field.substring(index + 1, index + 4), 8));
                index += 3;
            } else {
                unescaped.append(field.charAt(index));
            }
        }
        return unescaped.toString();
    }

    private static boolean octalTripleAt(String field, int start) {
        if (start + 3 > field.length()) {
            return false;
        }
        for (int index = start; index < start + 3; index++) {
            if (field.charAt(index) < '0' || field.charAt(index) > '7') {
                return false;
            }
        }
        return true;
    }
}
