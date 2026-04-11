package eu.domibus.core.util.backup;

import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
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

    private final boolean preserveFileDate = Boolean.parseBoolean(
            System.getProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_BACKUP_PRESERVE_FILE_DATE, "true"));

    public void backupFileInLocation(File originalFile, String location) throws IOException {
        final File backupFile = createBackupFileInLocation(originalFile, location);
        copyBackUpFile(originalFile, backupFile);
    }

    protected void copyBackUpFile(File originalFile, File backupFile) throws IOException {
        LOG.debug("Backing up file [{}] to file [{}]", originalFile, backupFile);
        try {
            FileUtils.copyFile(originalFile, backupFile, preserveFileDate);
        } catch (IOException e) {
            throw new IOException(String.format("Could not back up file [%s] to [%s]", originalFile, backupFile), e);
        }
    }

    protected String getCurrentTime(DateTimeFormatter dateTimeFormatter) {
        return java.time.LocalDateTime.now(ZoneOffset.UTC).format(dateTimeFormatter);
    }

    protected File createBackupFileInLocation(File originalFile, String backupLocation) throws IOException {
        File backupPath = new File(backupLocation);
        if (!Files.exists(Paths.get(backupLocation).normalize())) {
            LOG.debug("Creating backup directory [{}]", backupLocation);
            try {
                FileUtils.forceMkdir(backupPath);
            } catch (IOException e) {
                throw new IOException("Could not create backup directory", e);
            }
        }
        return getBackupFile(originalFile, backupPath);
    }

    protected File getBackupFile(File originalFile, File backupPath) {
        String backupFileName = originalFile.getName() + BACKUP_EXT + getCurrentTime(BACKUP_FILE_FORMATTER);
        File newBackupFile = new File(backupPath, backupFileName);
        if (newBackupFile.exists()) {
            newBackupFile = new File(backupPath, backupFileName + "." + (Math.random() + "").substring(2));
        }
        return newBackupFile;
    }
}
