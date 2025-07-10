package eu.domibus.core.util.backup;

import eu.domibus.configuration.spi.DomibusResource;

import java.io.IOException;
import java.util.List;

/**
 * @author Ion Perpegel
 * @since 4.1.1
 * <p>
 * Utility service used to back-up files before updating them.
 */
public interface BackupService {

    /**
     * Creates a copy of the originalFile, in the same folder.
     *
     * @param originalFile the file to be backed-up.
     * @throws IOException when the backup file cannot be written.
     * @implNote The backup file is named using the following convention: original_filename.backup-yyyy-MM-dd_HH_mm_ss.SSS
     */
    void backupFile(String originalFile);

    byte[] writeLinesAsBytes(List<String> lines);

    void backupFile(String originalFile, String subFolder);

    /**
     * Creates a copy of the originalFile, in the backup folder.
     * Does not close originalFile.
     *
     * @param originalFile the file to be backed-up.
     * @throws eu.domibus.api.exceptions.DomibusCoreException when the backup file cannot be written.
     * @implNote The backup file is named using the following convention: original_filename.backup-yyyy-MM-dd_HH_mm_ss.SSS
     */
    void backupFileInLocation(DomibusResource originalFile, String trustStoreBackupLocation);

    /**
     * Backs up the specified configuration resource to the given location if the resource is older
     * than the specified timeout duration.
     * Does not close the configurationResource.
     *
     * @param configurationResource the resource to be evaluated and potentially backed up
     * @param location the target directory where the backup should be created
     * @param timeout the age threshold (in minutes) of the resource; resources older than this will be backed up
     */
    void backupFileIfOlderThan(DomibusResource configurationResource, String location, Integer timeout);

    /**
     * Deletes backup files related to the specified original file if their count exceeds the allowed maximum.
     * Does not close the originalFile.
     *
     * @param originalFile the original file for which the associated backups are managed
     * @param maxFilesToKeep the maximum number of backup files to retain
     */
    void deleteBackupsIfMoreThan(DomibusResource originalFile, Integer maxFilesToKeep);
}
