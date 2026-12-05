package eu.domibus.core.util.backup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupFileServiceImplTest {

    private static final String STORE = "gateway_truststore.jks";

    private static final String STORE_CONTENT = "the-store-material";

    @TempDir
    Path securityDirectory;

    private final BackupFileServiceImpl backupFileService = new BackupFileServiceImpl();

    private Path anOriginalStore() throws IOException {
        Path store = securityDirectory.resolve(STORE);
        Files.writeString(store, STORE_CONTENT, StandardCharsets.UTF_8);
        return store;
    }

    private Path backupDirectory() {
        return securityDirectory.resolve("backups");
    }

    @Test
    void aCompletedBackupHoldsTheOriginalBytesUnderItsOwnMode() throws IOException {
        Path store = anOriginalStore();

        backupFileService.backupFileInLocation(store.toFile(), backupDirectory().toString());

        List<Path> backups = filesIn(backupDirectory());
        assertEquals(1, backups.size());
        Path backup = backups.get(0);
        assertTrue(backup.getFileName().toString().startsWith(STORE + BackupFileServiceImpl.BACKUP_EXT));
        assertFalse(backup.getFileName().toString().endsWith(BackupFileServiceImpl.PENDING_SUFFIX));
        assertEquals(STORE_CONTENT, Files.readString(backup, StandardCharsets.UTF_8));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(backup));
        assertEquals(STORE_CONTENT, Files.readString(store, StandardCharsets.UTF_8));
    }

    /**
     * Two backups taken inside the same label, over a directory that already holds that name and
     * the suffixed one. Each takes a name of its own and no previous backup is touched, which is
     * what the check before the rename is for.
     */
    @Test
    void aBackupNeverTakesTheNameOfOneAlreadyThere() throws IOException {
        Path store = anOriginalStore();
        BackupFileServiceImpl atAFixedLabel = new BackupFileServiceImpl() {
            @Override
            protected String getCurrentTime(DateTimeFormatter dateTimeFormatter) {
                return "2026-09-07_10_00_00.000";
            }
        };
        Files.createDirectories(backupDirectory());
        Path historical = backupDirectory().resolve(STORE + BackupFileServiceImpl.BACKUP_EXT + "2026-09-07_10_00_00.000");
        Files.writeString(historical, "an-older-backup", StandardCharsets.UTF_8);
        Path historicalSuffixed = backupDirectory().resolve(historical.getFileName() + ".1");
        Files.writeString(historicalSuffixed, "an-older-suffixed-backup", StandardCharsets.UTF_8);

        atAFixedLabel.backupFileInLocation(store.toFile(), backupDirectory().toString());
        atAFixedLabel.backupFileInLocation(store.toFile(), backupDirectory().toString());

        assertEquals(4, filesIn(backupDirectory()).size());
        assertEquals("an-older-backup", Files.readString(historical, StandardCharsets.UTF_8));
        assertEquals("an-older-suffixed-backup", Files.readString(historicalSuffixed, StandardCharsets.UTF_8));
        assertEquals(2, filesIn(backupDirectory()).stream()
                .filter(backup -> hasContent(backup, STORE_CONTENT))
                .count());
    }

    /**
     * A copy that dies partway publishes nothing. What it may leave is an attempt under a name no
     * reader takes for a backup, and here even that is cleaned up.
     *
     * <p>The empty directory at the end is not enough on its own: copying straight into a completed
     * name and removing it only on failure would end the same way, and would mean that every
     * successful copy passes through a name a reader counts as a backup while it is still partial.
     * So the name the copy is handed is asserted while the copy is in flight, together with the
     * absence of any completed name at that moment.
     */
    @Test
    void anInterruptedCopyPublishesNoBackupAndLeavesNoAttemptBehind() throws IOException {
        Path store = anOriginalStore();
        IOException copyFailure = new IOException("the copy stopped partway");
        BackupFileServiceImpl failingHalfway = new BackupFileServiceImpl() {
            @Override
            protected void copyBackUpFile(File originalFile, File backupFile) throws IOException {
                Files.writeString(backupFile.toPath(), "half-", StandardCharsets.UTF_8);

                assertTrue(backupFile.getName().endsWith(".pending"),
                        "a copy in flight must be writing under the pending name, not under a completed one: "
                                + backupFile.getName());
                assertEquals(List.of(backupFile.toPath()), filesIn(backupDirectory()),
                        "no completed backup name may exist while the copy is still running");

                throw copyFailure;
            }
        };

        IOException raised = assertThrows(IOException.class,
                () -> failingHalfway.backupFileInLocation(store.toFile(), backupDirectory().toString()));

        assertSame(copyFailure, raised);
        assertEquals(List.of(), filesIn(backupDirectory()));
    }

    /** The failure that stopped the backup is the one the caller gets, naming both ends of the copy. */
    @Test
    void aFailedCopyReportsWhatItWasCopyingAndWhereTo() throws IOException {
        Path store = anOriginalStore();
        Files.createDirectories(backupDirectory());
        Files.setPosixFilePermissions(store, Set.of());

        try {
            IOException raised = assertThrows(IOException.class,
                    () -> backupFileService.backupFileInLocation(store.toFile(), backupDirectory().toString()));

            assertTrue(raised.getMessage().contains(STORE));
            assertTrue(raised.getMessage().contains(backupDirectory().toString()));
            assertEquals(List.of(), filesIn(backupDirectory()));
        } finally {
            Files.setPosixFilePermissions(store, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        }
    }

    /**
     * A backup directory the filesystem refuses to create keeps the filesystem's own failure as its
     * cause, which is the only witness of why: a read-only medium, a denied permission and a full
     * one would otherwise read alike.
     */
    @Test
    void aBackupDirectoryThatCannotBeCreatedReportsWhatTheFilesystemSaid() throws IOException {
        Path store = anOriginalStore();
        Set<PosixFilePermission> securityDirectoryMode = Files.getPosixFilePermissions(securityDirectory);
        Files.setPosixFilePermissions(securityDirectory, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_EXECUTE));

        try {
            IOException raised = assertThrows(IOException.class,
                    () -> backupFileService.backupFileInLocation(store.toFile(), backupDirectory().toString()));

            assertEquals("Could not create backup directory", raised.getMessage());
            AccessDeniedException refusal = assertInstanceOf(AccessDeniedException.class, raised.getCause());
            assertEquals(backupDirectory().toString(), refusal.getFile());
            assertFalse(Files.exists(backupDirectory()));
        } finally {
            Files.setPosixFilePermissions(securityDirectory, securityDirectoryMode);
        }
    }

    private static boolean hasContent(Path file, String expected) {
        try {
            return expected.equals(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException unreadable) {
            return false;
        }
    }

    private static List<Path> filesIn(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.sorted().toList();
        }
    }
}
