package eu.domibus.core.util.backup;

import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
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
     * What a backup found, and the whole of what a caller may conclude from a normal return. There
     * are two normal outcomes and no third value standing for a failure: an operation that could
     * not determine the absence, could not read the original or could not complete the copy raises,
     * because a caller reading past it would go on to overwrite content nothing protects.
     */
    enum BackupOutcome {

        /** A recoverable copy of the previous content exists. */
        BACKED_UP,

        /**
         * There was nothing to protect, confirmed by looking for it. Creating the destination may
         * be legitimate from here, and this never means that a backup was made.
         */
        NO_ORIGINAL
    }

    /**
     * Creates a copy of the originalFile, in the same folder.
     *
     * @param originalFile the file to be backed-up.
     * @throws IOException when the backup file cannot be written.
     * @implNote The backup file is named using the following convention: original_filename.backup-yyyy-MM-dd_HH_mm_ss.SSS
     */
    void backupFile(String originalFile);

    byte[] writeLinesAsBytes(List<String> lines);

    /**
     * Creates a copy of the originalFile, in the given sub folder of the folder it lives in.
     *
     * @param originalFile the file to be backed-up.
     * @param subFolder    the backup folder, relative to the original file's own folder.
     * @return whether the previous content was copied or there was none to copy.
     * @throws DomibusConfigurationManagerSpiException when the absence cannot be determined, the
     *                                                 original cannot be read or the copy cannot
     *                                                 be completed.
     * @throws DomibusCoreException when the original cannot be closed after the copy.
     * @throws HarmonyImmutableDeliveryException when the medium the original is delivered on is
     *                                           read-only, so no copy can be written beside it.
     */
    BackupOutcome backupFile(String originalFile, String subFolder);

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
