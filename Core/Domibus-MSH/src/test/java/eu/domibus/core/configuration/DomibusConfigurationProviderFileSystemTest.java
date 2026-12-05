package eu.domibus.core.configuration;

import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.configuration.spi.DomibusResourceNotFoundException;
import eu.domibus.core.util.backup.BackupFileServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomibusConfigurationProviderFileSystemTest {

    private static final String STORE_MODE = "rw-r-----";

    private static final String KEY_NAME = "encrypted.key";

    private static final String KEY_DESCRIPTION = "encryptedKey";

    @TempDir
    Path configurationDirectory;

    private DomibusConfigurationProviderFileSystem provider;

    @BeforeEach
    void configureTheProviderOnTheTemporaryConfigurationDirectory() {
        provider = new DomibusConfigurationProviderFileSystem();
        provider.domibusConfigLocation = configurationDirectory.toString();
        provider.resolver = new PathMatchingResourcePatternResolver();
        provider.backupFileService = new BackupFileServiceImpl();
    }

    @Test
    void aResourceThatIsThereIsReadWithItsContentAndItsLocation() throws IOException {
        Path key = configurationDirectory.resolve(KEY_NAME);
        Files.writeString(key, "the-key-material", StandardCharsets.UTF_8);

        try (DomibusResource resource = provider.getResource(KEY_NAME, KEY_DESCRIPTION)) {
            assertEquals(KEY_NAME, resource.getName());
            assertEquals(key.toString(), resource.getLocation());
            assertEquals(configurationDirectory.toString(), resource.getParentLocation());
            assertEquals("the-key-material",
                    new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        }
        assertTrue(provider.exists(KEY_NAME));
    }

    @Test
    void aFreeNameIsTheOnlyThingThatAnswersAbsent() {
        assertFalse(provider.exists(KEY_NAME));

        DomibusResourceNotFoundException absence = assertThrows(
                DomibusResourceNotFoundException.class,
                () -> provider.getResource(KEY_NAME, KEY_DESCRIPTION));

        assertTrue(absence.getMessage().contains(KEY_NAME));
    }

    /**
     * Two locations that cannot be inspected at all, one refused by permissions and one whose
     * parent is not a directory. Neither may answer absent, because a caller would read that
     * silence as permission to write.
     */
    @Test
    void aLocationThatCannotBeInspectedRaisesInsteadOfAnsweringAbsent() throws IOException {
        Path unsearchable = Files.createDirectory(configurationDirectory.resolve("security"));
        Files.writeString(unsearchable.resolve(KEY_NAME), "the-key-material", StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(unsearchable, PosixFilePermissions.fromString("rw-------"));
        Files.writeString(configurationDirectory.resolve("plain.txt"), "not a directory", StandardCharsets.UTF_8);

        try {
            for (String uninspectable : List.of("security/" + KEY_NAME, "plain.txt/" + KEY_NAME)) {
                DomibusConfigurationManagerSpiException uncertainty = assertThrows(
                        DomibusConfigurationManagerSpiException.class, () -> provider.exists(uninspectable));
                assertFalse(uncertainty instanceof DomibusResourceNotFoundException);

                DomibusConfigurationManagerSpiException readUncertainty = assertThrows(
                        DomibusConfigurationManagerSpiException.class,
                        () -> provider.getResource(uninspectable, KEY_DESCRIPTION));
                assertFalse(readUncertainty instanceof DomibusResourceNotFoundException);
            }
        } finally {
            Files.setPosixFilePermissions(unsearchable, PosixFilePermissions.fromString("rwx------"));
        }
    }

    /** The name is taken by the link itself, whatever it leads to, so a creation has no right to it. */
    @Test
    void aLinkWhoseReferentIsGoneStillOccupiesItsName() throws IOException {
        Files.createSymbolicLink(configurationDirectory.resolve(KEY_NAME), configurationDirectory.resolve("gone"));

        assertTrue(provider.exists(KEY_NAME));
    }

    /**
     * The same dangling link read instead of inspected: the entry was observed and the read then
     * failed, which is the operation failing and not the name being free.
     */
    @Test
    void aReadThatFailsAfterTheEntryWasObservedIsNotAnAbsence() throws IOException {
        Files.createSymbolicLink(configurationDirectory.resolve(KEY_NAME), configurationDirectory.resolve("gone"));

        DomibusConfigurationManagerSpiException readFailure = assertThrows(
                DomibusConfigurationManagerSpiException.class,
                () -> provider.getResource(KEY_NAME, KEY_DESCRIPTION));

        assertFalse(readFailure instanceof DomibusResourceNotFoundException);
        assertInstanceOf(IOException.class, readFailure.getCause());
    }

    @Test
    void creatingSettlesTheContentUnderTheStoreModeAndClosesWhatItWasHanded() throws IOException {
        ClosingRecorder content = new ClosingRecorder("the-key-material");

        provider.createResource(resource(content));

        Path key = configurationDirectory.resolve(KEY_NAME);
        assertEquals("the-key-material", Files.readString(key, StandardCharsets.UTF_8));
        assertEquals(PosixFilePermissions.fromString(STORE_MODE), Files.getPosixFilePermissions(key));
        assertTrue(content.closed);
        assertEquals(List.of(key), filesIn(configurationDirectory));
    }

    /**
     * A taken name is refused rather than replaced, by an ordinary file and by a link whose
     * referent is gone, and neither is touched. This method never falls back to replacing.
     */
    @Test
    void creatingRefusesATakenNameAndLeavesItExactlyAsItWas() throws IOException {
        Path key = configurationDirectory.resolve(KEY_NAME);
        Files.writeString(key, "the-key-in-place", StandardCharsets.UTF_8);

        assertThrows(DomibusConfigurationManagerSpiException.class,
                () -> provider.createResource(resource(new ClosingRecorder("the-new-key"))));
        assertEquals("the-key-in-place", Files.readString(key, StandardCharsets.UTF_8));
        assertEquals(List.of(key), filesIn(configurationDirectory));

        Files.delete(key);
        Files.createSymbolicLink(key, configurationDirectory.resolve("gone"));

        assertThrows(DomibusConfigurationManagerSpiException.class,
                () -> provider.createResource(resource(new ClosingRecorder("the-new-key"))));
        assertTrue(Files.isSymbolicLink(key));
        assertEquals(List.of(key), filesIn(configurationDirectory));
    }

    /**
     * A location an operator already wrote as a URL, in the two shapes this platform produces: the
     * catalog prefixes a path with {@code file://}, and this provider's own absolute form prefixes
     * it with {@code file:///}, which is the four-slash shape. Both must read the file they name,
     * with its real name, location, parent and timestamp.
     *
     * <p>Inspecting a place other than the one that gets opened is the defect this pins. A URL
     * computed a second time as a plain path lands under the configuration directory, where
     * nothing is, and the read fails reporting an absence for a file that is there.
     */
    @Test
    void aLocationWrittenAsAUrlIsInspectedAndOpenedAtTheSamePlace() throws IOException {
        Path broker = configurationDirectory.resolve("activemq.xml");
        Files.writeString(broker, "<broker/>", StandardCharsets.UTF_8);
        // a whole second, so no filesystem's sub-second granularity can move it under the assertion
        Instant brokerStamp = Instant.parse("2020-02-29T12:34:56Z");
        Files.setLastModifiedTime(broker, FileTime.from(brokerStamp));

        for (String url : List.of("file://" + broker, "file:///" + broker)) {
            try (DomibusResource resource = provider.getResource(url, KEY_DESCRIPTION)) {
                assertEquals("activemq.xml", resource.getName());
                assertEquals(broker.toString(), resource.getLocation());
                assertEquals(configurationDirectory.toString(), resource.getParentLocation());
                assertEquals(brokerStamp, resource.getLastModified());
                assertEquals("<broker/>",
                        new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * The conversion from URL to file is the resolver's, not a prefix this code strips. A name
     * carrying an encoded space is what tells the two apart: a textual conversion hands back a
     * path that still says {@code %20} and finds nothing.
     */
    @Test
    void aUrlWhoseNameCarriesAnEncodedSpaceResolvesToTheFileItNames() throws IOException {
        Path spaced = configurationDirectory.resolve("active mq.xml");
        Files.writeString(spaced, "<broker/>", StandardCharsets.UTF_8);

        try (DomibusResource resource = provider.getResource(
                "file://" + configurationDirectory + "/active%20mq.xml", KEY_DESCRIPTION)) {
            assertEquals("active mq.xml", resource.getName());
            assertEquals(spaced.toString(), resource.getLocation());
            assertEquals("<broker/>",
                    new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /**
     * Entering through a URL changes where the provider looks and nothing about what its answers
     * mean: only a confirmed absence is absent, a location that cannot be inspected raises, and a
     * link whose referent is gone occupies its name and fails on the read.
     */
    @Test
    void theDistinctionsHoldWhenTheLocationArrivesAsAUrl() throws IOException {
        DomibusResourceNotFoundException absence = assertThrows(
                DomibusResourceNotFoundException.class,
                () -> provider.getResource("file://" + configurationDirectory + "/absent.key", KEY_DESCRIPTION));
        assertTrue(absence.getMessage().contains("absent.key"));

        Path unsearchable = Files.createDirectory(configurationDirectory.resolve("security"));
        Files.writeString(unsearchable.resolve(KEY_NAME), "the-key-material", StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(unsearchable, PosixFilePermissions.fromString("rw-------"));
        try {
            DomibusConfigurationManagerSpiException uncertainty = assertThrows(
                    DomibusConfigurationManagerSpiException.class,
                    () -> provider.getResource("file://" + unsearchable + "/" + KEY_NAME, KEY_DESCRIPTION));
            assertFalse(uncertainty instanceof DomibusResourceNotFoundException);
        } finally {
            Files.setPosixFilePermissions(unsearchable, PosixFilePermissions.fromString("rwx------"));
        }

        Path dangling = configurationDirectory.resolve(KEY_NAME);
        Files.createSymbolicLink(dangling, configurationDirectory.resolve("gone"));
        DomibusConfigurationManagerSpiException readFailure = assertThrows(
                DomibusConfigurationManagerSpiException.class,
                () -> provider.getResource("file://" + dangling, KEY_DESCRIPTION));
        assertFalse(readFailure instanceof DomibusResourceNotFoundException);
    }

    /**
     * A resolved resource that has no local representation at all. The conversion refuses it with
     * a {@link FileNotFoundException}, which says the resource does not live in the file system and
     * never that the file is missing, so answering an absence here would license a caller to settle
     * new material over a location it cannot even see.
     */
    @Test
    void aResourceWithNoLocalRepresentationFailsAndIsNeverAnAbsence() {
        provider.resolver = new PathMatchingResourcePatternResolver() {
            @Override
            public Resource getResource(String location) {
                return new ByteArrayResource("not on any filesystem".getBytes(StandardCharsets.UTF_8));
            }
        };

        DomibusConfigurationManagerSpiException failure = assertThrows(
                DomibusConfigurationManagerSpiException.class,
                () -> provider.getResource(KEY_NAME, KEY_DESCRIPTION));

        assertFalse(failure instanceof DomibusResourceNotFoundException);
        assertInstanceOf(FileNotFoundException.class, failure.getCause());
    }

    /**
     * Whether the read-only medium met the backup at its directory or at its pending copy inside
     * an existing one, the backup it refuses is the delivery refusing the mutation, reported for
     * the original. A mount cannot be made from a test, so the failure the filesystem raises there
     * is handed to the provider by the backup it calls.
     */
    @Test
    void aBackupTheReadOnlyMediumRefusesLeavesAsTheDeliveryRefusal() {
        Path backups = configurationDirectory.resolve("backups");
        FileSystemException atThePendingCopy = new FileSystemException(
                backups.resolve(KEY_NAME + ".backup-2026-10-05_10_00_00.000-1.pending").toString(),
                null, "Read-only file system");
        IOException atTheDirectory = new IOException("Could not create backup directory",
                new FileSystemException(backups.toString(), null, "Read-only file system"));

        for (IOException backupFailure : List.of(atThePendingCopy, atTheDirectory)) {
            provider.backupFileService = new BackupFileServiceImpl() {
                @Override
                public void backupFileInLocation(File originalFile, String location) throws IOException {
                    throw backupFailure;
                }
            };

            HarmonyImmutableDeliveryException refusal = assertThrows(HarmonyImmutableDeliveryException.class,
                    () -> provider.backupResource(resource(new ClosingRecorder("the-key-material")), "backups"));

            assertEquals(configurationDirectory.resolve(KEY_NAME).toString(), refusal.getPath());
            assertEquals(DeliveryShape.READ_ONLY_DELIVERY, refusal.getDeliveryShape());
            assertSame(backupFailure, refusal.getCause());
        }
    }

    /**
     * A backup refused for any other cause stays the provider failure it is, so no failure of the
     * filesystem is taken for a read-only delivery because of its family. The refusal is real: an
     * existing backup directory the test user cannot write, met at the pending copy.
     */
    @Test
    void aBackupRefusedForLackOfPermissionStaysAProviderFailure() throws IOException {
        Files.writeString(configurationDirectory.resolve(KEY_NAME), "the-key-material", StandardCharsets.UTF_8);
        Path backups = Files.createDirectory(configurationDirectory.resolve("backups"));
        Files.setPosixFilePermissions(backups, PosixFilePermissions.fromString("r-x------"));

        try {
            DomibusConfigurationManagerSpiException failure = assertThrows(
                    DomibusConfigurationManagerSpiException.class,
                    () -> provider.backupResource(resource(new ClosingRecorder("the-key-material")), "backups"));

            assertInstanceOf(AccessDeniedException.class, failure.getCause());
        } finally {
            Files.setPosixFilePermissions(backups, PosixFilePermissions.fromString("rwx------"));
        }
    }

    private DomibusResource resource(InputStream content) {
        return new DomibusResource(KEY_NAME, KEY_DESCRIPTION, KEY_NAME,
                configurationDirectory.toString(), content, Instant.EPOCH);
    }

    private static List<Path> filesIn(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.sorted().toList();
        }
    }

    /** An input stream that records whether the method it was handed to closed it. */
    private static final class ClosingRecorder extends ByteArrayInputStream {

        private boolean closed;

        private ClosingRecorder(String content) {
            super(content.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
