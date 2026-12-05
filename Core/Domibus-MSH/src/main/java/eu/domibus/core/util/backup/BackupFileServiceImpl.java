package eu.domibus.core.util.backup;

import eu.domibus.core.util.HarmonyFileWriter;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * @author Ion Perpegel
 * @since 4.1.1
 * <p>
 * Utility service used to back-up files before updating them.
 */
public class BackupFileServiceImpl {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(BackupFileServiceImpl.class);

    protected static final String BACKUP_EXT = ".backup-";
    protected static final DateTimeFormatter BACKUP_FILE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH_mm_ss.SSS");
    protected static final String BACKUP_FOLDER_NAME = "backups";

    /** What an attempt still being copied is called, so nothing ever reads it as a backup. */
    protected static final String PENDING_SUFFIX = ".pending";

    /**
     * How many names a backup will try before giving up. A collision is a backup taken in the same
     * millisecond or an older one that already carries a suffix, so a handful is generous, and a
     * bound means the search ends rather than spinning on a directory it cannot read.
     */
    private static final int COMPLETED_NAME_CANDIDATES = 100;

    /**
     * The copy lands under a name nothing reads as a backup, and only a complete copy takes a
     * backup's name. What is published is therefore either absent or whole, so an interrupted
     * attempt leaves a distinguishable remnant rather than a truncated file that looks like a
     * recovery copy.
     *
     * <p>The final name is checked before the rename, which replaces as {@link HarmonyFileWriter}
     * describes, so what keeps a completed backup from being overwritten is that check together
     * with the arbitration the calling operation holds. Neither the check nor the unique staging
     * name excludes a writer outside that arbitration.
     */
    public void backupFileInLocation(File originalFile, String location) throws IOException {
        final Path backupDirectory = createBackupDirectory(location);
        final Path pending = Files.createTempFile(backupDirectory,
                originalFile.getName() + BACKUP_EXT + getCurrentTime(BACKUP_FILE_FORMATTER) + "-", PENDING_SUFFIX);
        try {
            Files.setPosixFilePermissions(pending, PosixFilePermissions.fromString(HarmonyFileWriter.OWNER_ONLY));
            copyBackUpFile(originalFile, pending.toFile());
            final Path completed = freeCompletedName(backupDirectory, originalFile);
            Files.move(pending, completed, StandardCopyOption.ATOMIC_MOVE);
            LOG.info("Backed up file [{}] to file [{}]", originalFile, completed);
        } catch (IOException | RuntimeException backupFailure) {
            try {
                Files.deleteIfExists(pending);
            } catch (IOException cleanupFailure) {
                backupFailure.addSuppressed(cleanupFailure);
            }
            throw backupFailure;
        }
    }

    /**
     * A backup name nothing occupies, with occupancy as {@link HarmonyFileWriter} defines it, so an
     * older backup taken inside the same millisecond and one that already carries a suffix both
     * send the search on instead of being overwritten. A name that cannot be inspected fails the
     * backup rather than being taken for free.
     */
    private Path freeCompletedName(Path backupDirectory, File originalFile) throws IOException {
        final String base = originalFile.getName() + BACKUP_EXT + getCurrentTime(BACKUP_FILE_FORMATTER);
        for (int candidate = 0; candidate < COMPLETED_NAME_CANDIDATES; candidate++) {
            Path name = backupDirectory.resolve(candidate == 0 ? base : base + "." + candidate);
            if (!HarmonyFileWriter.destinationTaken(name)) {
                return name;
            }
        }
        throw new IOException(String.format("Could not find a free backup name for [%s] in [%s]",
                originalFile, backupDirectory));
    }

    /**
     * The bytes are streamed into the file that already exists under its final mode. A copy that
     * recreates the destination, which is what replacing it does, would settle it under the
     * process umask instead and undo the mode set before the first byte. The original's
     * modification date is deliberately not carried over: network filesystems such as Azure Files
     * SMB refuse to set it on the copy, and a backup's mtime has no consumer.
     */
    protected void copyBackUpFile(File originalFile, File backupFile) throws IOException {
        LOG.debug("Backing up file [{}] to file [{}]", originalFile, backupFile);
        try (OutputStream copy = Files.newOutputStream(
                backupFile.toPath(), StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            Files.copy(originalFile.toPath(), copy);
        } catch (IOException e) {
            throw new IOException(String.format("Could not back up file [%s] to [%s]", originalFile, backupFile), e);
        }
    }

    protected String getCurrentTime(DateTimeFormatter dateTimeFormatter) {
        return java.time.LocalDateTime.now(ZoneOffset.UTC).format(dateTimeFormatter);
    }

    protected Path createBackupDirectory(String backupLocation) throws IOException {
        File backupPath = new File(backupLocation);
        if (!Files.exists(Paths.get(backupLocation).normalize())) {
            LOG.debug("Creating backup directory [{}]", backupLocation);
            try {
                Files.createDirectories(backupPath.toPath());
            } catch (IOException e) {
                throw new IOException("Could not create backup directory", e);
            }
        }
        return backupPath.toPath();
    }
}
