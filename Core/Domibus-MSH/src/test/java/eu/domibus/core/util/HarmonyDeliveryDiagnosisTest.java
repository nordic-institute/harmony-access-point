package eu.domibus.core.util;

import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyDeliveryDiagnosisTest {

    @TempDir
    Path securityDirectory;

    @Test
    void theDiagnosisRecognisesADestinationThatIsItselfAMountPoint() {
        assertTrue(HarmonyDeliveryDiagnosis.diagnoseMountPoint(
                Paths.get("/var/lib/harmony-ap/ap-truststore.p12"), mountinfoLines()));
    }

    @Test
    void theDiagnosisAnswersNoForADestinationInsideAMountedDirectory() {
        assertFalse(HarmonyDeliveryDiagnosis.diagnoseMountPoint(
                Paths.get("/var/lib/harmony-ap/security/ap-keystore.p12"), mountinfoLines()));
    }

    /** The kernel escapes the characters that would otherwise split a field, a space as 040. */
    @Test
    void theDiagnosisUndoesTheOctalEscapesOfAMountPointHoldingASpace() {
        assertTrue(HarmonyDeliveryDiagnosis.diagnoseMountPoint(
                Paths.get("/var/lib/harmony-ap/my store.p12"), mountinfoLines()));
    }

    @Test
    void theDiagnosisIgnoresALineTooShortToCarryAMountPoint() {
        assertFalse(HarmonyDeliveryDiagnosis.diagnoseMountPoint(
                Paths.get("/var/lib/harmony-ap/ap-truststore.p12"), List.of("", "120 111 0:46")));
    }

    /** A mounted file is named as such even on read-only storage, because a rename fails on it first. */
    @Test
    void theDeliveryShapeOfAMountedFileIsASingleFileMount() {
        Path mounted = Paths.get("/var/lib/harmony-ap/ap-truststore.p12");

        assertEquals(Optional.of(DeliveryShape.SINGLE_FILE_MOUNT), HarmonyDeliveryDiagnosis.deliveryShape(mounted, mountinfoLines(), false));
        assertEquals(Optional.of(DeliveryShape.SINGLE_FILE_MOUNT), HarmonyDeliveryDiagnosis.deliveryShape(mounted, mountinfoLines(), true));
    }

    @Test
    void theDeliveryShapeOfAFileInAReadOnlyDirectoryIsAReadOnlyDelivery() {
        assertEquals(Optional.of(DeliveryShape.READ_ONLY_DELIVERY), HarmonyDeliveryDiagnosis.deliveryShape(
                Paths.get("/var/lib/harmony-ap/security/ap-keystore.p12"), mountinfoLines(), true));
    }

    @Test
    void aFileInAWritableDirectoryHasNoKnownImmutableDeliveryShape() {
        assertEquals(Optional.empty(), HarmonyDeliveryDiagnosis.deliveryShape(
                Paths.get("/var/lib/harmony-ap/security/ap-keystore.p12"), mountinfoLines(), false));
    }

    /** A medium that cannot be inspected is not called immutable: nothing has failed to witness it. */
    @Test
    void aDestinationThatCannotBeInspectedHasNoKnownImmutableDeliveryShape() {
        assertEquals(Optional.empty(), HarmonyDeliveryDiagnosis.deliveryShape(
                securityDirectory.resolve("absent-directory").resolve("ap-keystore.p12")));
    }

    /** Shaped exactly as the kernel writes them, a bind-mounted file among ordinary mounts. */
    private static List<String> mountinfoLines() {
        return List.of(
                "111 72 0:52 / / rw,relatime - overlay overlay rw,lowerdir=/snapshots/1",
                "113 111 0:61 / /proc rw,nosuid,nodev,noexec,relatime - proc proc rw",
                "120 111 0:46 /host/ap-truststore.p12 /var/lib/harmony-ap/ap-truststore.p12"
                        + " rw,nosuid,nodev,relatime - virtiofs virtiofs2 rw,ignore_atime",
                "121 111 0:46 /host/my\\040store.p12 /var/lib/harmony-ap/my\\040store.p12"
                        + " rw,nosuid,nodev,relatime - virtiofs virtiofs2 rw,ignore_atime",
                "122 111 0:47 / /var/lib/harmony-ap/security rw,relatime - ext4 /dev/sda1 rw");
    }
}
