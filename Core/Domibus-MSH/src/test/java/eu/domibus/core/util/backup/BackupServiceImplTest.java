package eu.domibus.core.util.backup;

import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.configuration.spi.DomibusResourceNotFoundException;
import eu.domibus.configuration.spi.SearchStrategy;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.util.DateUtilImpl;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static eu.domibus.core.util.backup.BackupServiceImpl.BACKUP_EXT;
import static eu.domibus.core.util.backup.BackupServiceImpl.BACKUP_FILE_FORMATTER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author Ion Perpegel
 * @since 4.1.1
 */
@SuppressWarnings({"unused", "DataFlowIssue"})
@ExtendWith(JMockitExtension.class)
public class BackupServiceImplTest {

    @Tested
    BackupServiceImpl backupService;

    @Injectable
    DateUtil dateUtil;

    @Tested
    DateUtilImpl dateUtilImpl;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    DomainContextProvider domainProvider;


    @Test
    public void testBackupFileName() {
        String timePart = "2019-07-15_23_01_01.111";
        final String originalFileName = "domibus.properties";
        final String parentDirectory = "home";

        new Expectations() {{
            dateUtil.getCurrentTime(BACKUP_FILE_FORMATTER);
            result = timePart;
        }};

        final File originalFile = new File(parentDirectory, originalFileName);
        final File backupFile = backupService.getBackupFile(originalFile);

        assertEquals(originalFileName + BACKUP_EXT + timePart, backupFile.getName());
        assertEquals(parentDirectory, backupFile.getParent());
    }

    @Test
    public void testTimestampFormatter(@Mocked LocalDateTime localDateTime) {
        final String expectedValue = "2019-09-02_15_01_55.123";

        new Expectations() {{
            localDateTime.format(BACKUP_FILE_FORMATTER);
            times = 1;
            result = expectedValue;
        }};

        String value = dateUtilImpl.getCurrentTime(BACKUP_FILE_FORMATTER);
        assertEquals(expectedValue, value);
    }

    @Test
    public void backupFileInLocation(@Injectable Domain currentDomain,
                                     @Injectable DomibusConfigurationManagerSpi domibusConfigurationManagerSpi) throws IOException {
        File originalFile = new File("testfile");
        String backupLocation = "testfile_backup";
        File backupFile = new File(backupLocation);

        DomibusResource configurationResource = new DomibusResource(backupLocation, backupLocation, backupLocation, null, null, null);

        new Expectations( backupService) {{
            new MockUp<DomibusConfigurationManagerSpiProvider>() {
                @Mock
                public DomibusConfigurationManagerSpi getConfigurationProvider() {
                    return domibusConfigurationManagerSpi;
                }
            };
        }};

        backupService.backupFileInLocation(configurationResource, backupLocation);

        new Verifications() {{
            domibusConfigurationManagerSpi.backupResource(configurationResource, backupLocation);
        }};
    }

    @Test
    public void createBackupFileInLocation() throws IOException {
        File originalFile = new File("testfile");
        final String backupLocation = "test_backupFile";
        File backupFile = new File(backupLocation);
        new Expectations(backupService) {{
            Files.exists(Paths.get(backupLocation).normalize());
            result = false;
        }};

        backupService.createBackupFileInLocation(originalFile, backupLocation);

        new Verifications() {{
            backupService.getBackupFile(originalFile, backupFile);
        }};
    }

    @Test
    public void getBackupFile() {
        String timePart = "2019-07-15_23_01_01.111";
        File originalFile = new File("test_file");
        final String backupLocation = "test_backupFile";
        File backupFile = new File(backupLocation);

        new Expectations() {{
            dateUtil.getCurrentTime(BACKUP_FILE_FORMATTER);
            result = timePart;
        }};
        File newBackupFile = backupService.getBackupFile(originalFile, backupFile);
        assertTrue(newBackupFile.getName().startsWith(originalFile.getName()));
    }

    private static final String STORE = "the.store";

    private static final String BACKUP_FOLDER = "backups";

    /** The provider this service reaches through its static holder. */
    private void theProviderIs(DomibusConfigurationManagerSpi provider) {
        new MockUp<DomibusConfigurationManagerSpiProvider>() {
            @Mock
            public DomibusConfigurationManagerSpi getConfigurationProvider() {
                return provider;
            }
        };
    }

    private static DomibusResource anOriginal(InputStream content) {
        return new DomibusResource(STORE, STORE, "/security/" + STORE, "/security", content, Instant.EPOCH);
    }

    @Test
    public void aCopiedOriginalAnswersBackedUpAndIsClosed(@Injectable DomibusConfigurationManagerSpi provider) {
        ClosingRecorder content = new ClosingRecorder(null);
        DomibusResource original = anOriginal(content);
        theProviderIs(provider);
        new Expectations() {{
            provider.getResource(STORE, STORE);
            result = original;
        }};

        assertEquals(BackupService.BackupOutcome.BACKED_UP, backupService.backupFile(STORE, BACKUP_FOLDER));

        assertTrue(content.closed);
        new Verifications() {{
            provider.backupResource(original, BACKUP_FOLDER);
        }};
    }

    /** A name confirmed free is the only thing that answers that there was nothing to protect. */
    @Test
    public void aConfirmedAbsenceAnswersNoOriginalAndCopiesNothing(@Injectable DomibusConfigurationManagerSpi provider) {
        theProviderIs(provider);
        new Expectations() {{
            provider.getResource(STORE, STORE);
            result = new DomibusResourceNotFoundException("There is nothing at [/security/" + STORE + "]");
        }};

        assertEquals(BackupService.BackupOutcome.NO_ORIGINAL, backupService.backupFile(STORE, BACKUP_FOLDER));

        new FullVerifications() {{
            provider.getResource(STORE, STORE);
        }};
    }

    /**
     * An original whose presence could not be determined is not an absence. Answering NO_ORIGINAL
     * here would hand the caller permission to write over content nothing has protected.
     */
    @Test
    public void anOriginalThatCannotBeInspectedFailsTheBackup(@Injectable DomibusConfigurationManagerSpi provider) {
        DomibusConfigurationManagerSpiException uncertainty =
                new DomibusConfigurationManagerSpiException("Could not tell whether there is anything at [/security/" + STORE + "]");
        theProviderIs(provider);
        new Expectations() {{
            provider.getResource(STORE, STORE);
            result = uncertainty;
        }};

        assertSame(uncertainty, assertThrows(DomibusConfigurationManagerSpiException.class,
                () -> backupService.backupFile(STORE, BACKUP_FOLDER)));
    }

    @Test
    public void aCopyThatFailsFailsTheBackupAndStillClosesTheOriginal(@Injectable DomibusConfigurationManagerSpi provider) {
        ClosingRecorder content = new ClosingRecorder(null);
        DomibusResource original = anOriginal(content);
        DomibusConfigurationManagerSpiException copyFailure =
                new DomibusConfigurationManagerSpiException("Could not backup file");
        theProviderIs(provider);
        new Expectations() {{
            provider.getResource(STORE, STORE);
            result = original;

            provider.backupResource(original, BACKUP_FOLDER);
            result = copyFailure;
        }};

        assertSame(copyFailure, assertThrows(DomibusConfigurationManagerSpiException.class,
                () -> backupService.backupFile(STORE, BACKUP_FOLDER)));
        assertTrue(content.closed);
    }

    /**
     * The original was there and then was not. That is this backup failing, and it must not come
     * back as the absence the acquisition phase alone can report, whatever the cause underneath.
     */
    @Test
    public void anOriginalThatDisappearsDuringTheCopyIsAFailureAndNotAnAbsence(@Injectable DomibusConfigurationManagerSpi provider) {
        DomibusResource original = anOriginal(new ClosingRecorder(null));
        DomibusResourceNotFoundException vanished =
                new DomibusResourceNotFoundException("There is nothing at [/security/" + STORE + "]");
        theProviderIs(provider);
        new Expectations() {{
            provider.getResource(STORE, STORE);
            result = original;

            provider.backupResource(original, BACKUP_FOLDER);
            result = vanished;
        }};

        assertSame(vanished, assertThrows(DomibusResourceNotFoundException.class,
                () -> backupService.backupFile(STORE, BACKUP_FOLDER)));
    }

    @Test
    public void anOriginalThatCannotBeClosedFailsTheBackupWithItsCause(@Injectable DomibusConfigurationManagerSpi provider) {
        IOException closeFailure = new IOException("the original would not close");
        DomibusResource original = anOriginal(new ClosingRecorder(closeFailure));
        theProviderIs(provider);
        new Expectations() {{
            provider.getResource(STORE, STORE);
            result = original;
        }};

        DomibusCoreException failure = assertThrows(DomibusCoreException.class,
                () -> backupService.backupFile(STORE, BACKUP_FOLDER));

        assertSame(closeFailure, failure.getCause());
    }

    /**
     * An attempt still being copied is not a backup, so it is never counted, never chosen to be
     * kept and never deleted as one. The provider opened it, so it is closed on the way out.
     */
    @Test
    public void anIncompleteAttemptIsNotOfferedAsABackup(@Injectable DomibusConfigurationManagerSpi provider) {
        ClosingRecorder pendingContent = new ClosingRecorder(null);
        DomibusResource pending = new DomibusResource(
                STORE + ".backup-2026-09-07_10_00_00.000-1234" + BackupFileServiceImpl.PENDING_SUFFIX,
                STORE, "/security/backups", "/security/backups", pendingContent, Instant.EPOCH);
        DomibusResource newest = new DomibusResource(STORE + ".backup-2026-09-07_10_00_00.000",
                STORE, "/security/backups", "/security/backups", null, Instant.ofEpochSecond(200));
        DomibusResource oldest = new DomibusResource(STORE + ".backup-2026-09-06_10_00_00.000",
                STORE, "/security/backups", "/security/backups", null, Instant.ofEpochSecond(100));
        theProviderIs(provider);
        new Expectations() {{
            provider.findFiles(anyString, anyString, (SearchStrategy) any, (List<String>) any, anyString);
            result = new ArrayList<>(Arrays.asList(pending, newest, oldest));
        }};

        backupService.deleteBackupsIfMoreThan(anOriginal(null), 1);

        assertTrue(pendingContent.closed);
        new Verifications() {{
            provider.deleteResource(oldest);
            times = 1;

            provider.deleteResource(pending);
            times = 0;
        }};
    }

    /** An input stream that records whether it was closed and can fail that close. */
    private static final class ClosingRecorder extends ByteArrayInputStream {

        private final IOException closeFailure;

        private boolean closed;

        private ClosingRecorder(IOException closeFailure) {
            super(new byte[0]);
            this.closeFailure = closeFailure;
        }

        @Override
        public void close() throws IOException {
            closed = true;
            if (closeFailure != null) {
                throw closeFailure;
            }
        }
    }
}
