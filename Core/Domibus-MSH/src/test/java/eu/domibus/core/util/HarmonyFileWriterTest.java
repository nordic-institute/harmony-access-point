package eu.domibus.core.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyFileWriterTest {

    private static final String OWNER_ONLY = "rw-------";

    private static final String SERVICE_GROUP_READABLE = "rw-r-----";

    @TempDir
    Path securityDirectory;

    @Test
    void writeAtomicallyCreatesTheDirectoryItsDestinationLivesIn() throws IOException {
        Path destination = securityDirectory.resolve("stores").resolve("ap-truststore.p12");

        HarmonyFileWriter.writeAtomically(destination, content("the-store"), SERVICE_GROUP_READABLE);

        assertTrue(Files.isRegularFile(destination));
        assertEquals("the-store", Files.readString(destination, StandardCharsets.UTF_8));
    }

    /**
     * The mode is set on the temporary file before any content reaches it, so the destination can
     * never appear under a wider mode than the one it settles under. What that ordering buys is
     * observable here as the mode the file carries once the rename has published it.
     */
    @Test
    void writeAtomicallySettlesTheFileUnderTheModeItWasGiven() throws IOException {
        Path destination = securityDirectory.resolve("ap-keystore.p12");

        HarmonyFileWriter.writeAtomically(destination, content("the-store"), OWNER_ONLY);

        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(destination));
    }

    @Test
    void writeAtomicallyReplacesTheContentOfAnExistingFileAndLeavesNoTemporaryFile() throws IOException {
        Path destination = securityDirectory.resolve("ap-truststore.p12");
        HarmonyFileWriter.writeAtomically(destination, content("the-first-store"), SERVICE_GROUP_READABLE);

        HarmonyFileWriter.writeAtomically(destination, content("the-uploaded-store"), SERVICE_GROUP_READABLE);

        assertEquals("the-uploaded-store", Files.readString(destination, StandardCharsets.UTF_8));
        assertEquals(List.of(destination), filesIn(securityDirectory));
    }

    /** A write that dies after its temporary file exists takes that file with it. */
    @Test
    void aFailedWriteLeavesNothingBesideTheDestination() throws IOException {
        Path destination = securityDirectory.resolve("ap-truststore.p12");

        assertThrows(IllegalArgumentException.class,
                () -> HarmonyFileWriter.writeAtomically(destination, content("the-store"), "not-a-mode"));

        assertFalse(Files.exists(destination));
        assertEquals(List.of(), filesIn(securityDirectory));
    }

    /**
     * The replacing method publishes by renaming a staged file into place, so what settles at the
     * destination is a different file from the one that was there. The identity of the entry is
     * what says so: a rename gives the name a new inode, while writing through the existing entry
     * keeps it. The in-place write over a sibling is the discriminating negative control, without
     * which an unchanged inode and a changed one would both look like a pass.
     *
     * <p>This case does not prove complete atomic publication. Publishing an empty temporary file
     * and filling it afterwards would change the inode too and would still satisfy a final content
     * check. It distinguishes replacement from writing over the existing inode, which is the whole
     * of its claim. A mounted single file is required to raise the corresponding refusal.
     */
    @Test
    void writeAtomicallyRenamesIntoPlaceWhenTheDestinationIsAnOrdinaryFile() throws IOException {
        Path destination = securityDirectory.resolve("ap-truststore.p12");
        Files.write(destination, content("the-previous-store"));
        Object inodeBefore = Files.getAttribute(destination, "unix:ino");

        HarmonyFileWriter.writeAtomically(destination, content("the-store"), SERVICE_GROUP_READABLE);

        assertEquals("the-store", Files.readString(destination, StandardCharsets.UTF_8));
        assertNotEquals(inodeBefore, Files.getAttribute(destination, "unix:ino"),
                "a replacing write publishes by rename, so the name must carry a different file afterwards");

        Path writtenInPlace = securityDirectory.resolve("ap-keystore.p12");
        Files.write(writtenInPlace, content("the-previous-store"));
        Object siblingBefore = Files.getAttribute(writtenInPlace, "unix:ino");
        Files.write(writtenInPlace, content("the-store"));

        assertEquals(siblingBefore, Files.getAttribute(writtenInPlace, "unix:ino"),
                "writing through the existing entry keeps its inode, which is what makes the check above discriminate");
    }

    @Test
    void writeNewSettlesTheCompleteContentUnderItsModeOnAFreeName() throws IOException {
        Path destination = securityDirectory.resolve("security").resolve("encrypted.key");

        HarmonyFileWriter.writeNew(destination, content("the-key-material"), OWNER_ONLY);

        assertEquals("the-key-material", Files.readString(destination, StandardCharsets.UTF_8));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(destination));
        assertEquals(List.of(destination), filesIn(destination.getParent()));
    }

    /**
     * An ordinary file and a link whose referent is gone both occupy the name, and neither is
     * touched: this method refuses instead of falling back to the replacing one.
     */
    @Test
    void writeNewRefusesATakenNameWhateverOccupiesIt() throws IOException {
        Path destination = securityDirectory.resolve("encrypted.key");
        HarmonyFileWriter.writeAtomically(destination, content("the-key-in-place"), OWNER_ONLY);

        assertThrows(FileAlreadyExistsException.class,
                () -> HarmonyFileWriter.writeNew(destination, content("the-new-key"), OWNER_ONLY));
        assertEquals("the-key-in-place", Files.readString(destination, StandardCharsets.UTF_8));
        assertEquals(List.of(destination), filesIn(securityDirectory));

        Files.delete(destination);
        Files.createSymbolicLink(destination, securityDirectory.resolve("gone"));

        assertThrows(FileAlreadyExistsException.class,
                () -> HarmonyFileWriter.writeNew(destination, content("the-new-key"), OWNER_ONLY));
        assertTrue(Files.isSymbolicLink(destination));
        assertEquals(List.of(destination), filesIn(securityDirectory));
    }

    /** A creation that dies after its temporary file exists takes that file with it. */
    @Test
    void aFailedCreationLeavesNothingBesideTheDestination() throws IOException {
        Path destination = securityDirectory.resolve("encrypted.key");

        assertThrows(IllegalArgumentException.class,
                () -> HarmonyFileWriter.writeNew(destination, content("the-key-material"), "not-a-mode"));

        assertFalse(Files.exists(destination));
        assertEquals(List.of(), filesIn(securityDirectory));
    }

    private static byte[] content(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private static List<Path> filesIn(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.sorted().toList();
        }
    }
}
