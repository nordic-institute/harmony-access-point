package eu.domibus.web.rest;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.ErrorRO;
import eu.domibus.web.rest.ro.HarmonyImmutableDeliveryRO;
import eu.domibus.web.rest.ro.HarmonyPropertyLockedRO;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXCEPTIONS_REST_ENABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TruststoreResourceBaseRefusalMappingTest {

    private static final String STORE_NAME = "domibus.truststore";

    private static final String REPLACEMENT_FAILURE = "Could not replace store domibus.truststore";

    private static final String BACKUP_FAILURE =
            "Could not backup file [/security/ap-truststore.p12] to [/security/backups]";

    private final DomibusPropertyProvider domibusPropertyProvider = mock(DomibusPropertyProvider.class);

    private final TruststoreResourceBase resource =
            new TestTruststoreResource(new ErrorHandlerService(domibusPropertyProvider));

    @Test
    void aDeliveryTheMediumCannotTakeAnswersConflictNamingTheStoreAndTheShape() {
        HarmonyImmutableDeliveryException refusal = new HarmonyImmutableDeliveryException(
                Paths.get("/var/lib/harmony-ap/ap-truststore.p12"),
                DeliveryShape.SINGLE_FILE_MOUNT,
                new IOException("Device or resource busy"));

        ResponseEntity<HarmonyImmutableDeliveryRO> answer = resource.handleImmutableDeliveryException(refusal);

        assertEquals(HttpStatus.CONFLICT, answer.getStatusCode());
        assertEquals(new HarmonyImmutableDeliveryRO(STORE_NAME, "/var/lib/harmony-ap/ap-truststore.p12",
                "SINGLE_FILE_MOUNT"), answer.getBody());
    }

    @Test
    void aReadOnlyDeliveryCarriesItsOwnShape() {
        HarmonyImmutableDeliveryException refusal = new HarmonyImmutableDeliveryException(
                Paths.get("/var/lib/harmony-ap/ap-truststore.p12"),
                DeliveryShape.READ_ONLY_DELIVERY,
                new IOException("Read-only file system"));

        ResponseEntity<HarmonyImmutableDeliveryRO> answer = resource.handleImmutableDeliveryException(refusal);

        assertEquals("READ_ONLY_DELIVERY", answer.getBody().deliveryShape());
    }

    /** A lock on one of the store's coordinates answers with the lock fields and keeps the message it composes. */
    @Test
    void aPropertyLockReachesTheLockAnswerWithItsVariableAndItsComposedMessage() {
        HarmonyPropertyLockedException lock = new HarmonyPropertyLockedException(
                "domibus.security.truststore.location", "OPERATOR", "HARMONY_IDENTITY_TRUSTSTORE_PATH",
                HarmonyPropertyLockedException.Reason.DECLARED, null);

        ResponseEntity<HarmonyPropertyLockedRO> answer = resource.handlePropertyLockedException(lock);

        assertEquals(HttpStatus.CONFLICT, answer.getStatusCode());
        assertEquals(new HarmonyPropertyLockedRO("domibus.security.truststore.location", "OPERATOR",
                "HARMONY_IDENTITY_TRUSTSTORE_PATH", "DECLARED", null), answer.getBody());
        assertTrue(lock.getMessage().contains("is managed by the deployment environment"));
    }

    /**
     * A denied permission is worded from its type, because its root carries only a path. Any other
     * reason is what the filesystem gave, and a root without one leaves the sentence and the file.
     */
    @Test
    void aFilesystemRootAnswersTheSentenceAboveItAndWhatTheFilesystemSaid() {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EXCEPTIONS_REST_ENABLE)).thenReturn(true);
        record Failure(Throwable underTheTop, String answer) {
        }

        for (Failure failure : List.of(
                new Failure(backupDirectoryStep(new AccessDeniedException("/security/backups")),
                        "Could not create backup directory: access denied [/security/backups]"),
                new Failure(backupDirectoryStep(new FileSystemException("/security/backups", null, "No space left on device")),
                        "Could not create backup directory: No space left on device [/security/backups]"),
                new Failure(new DomibusConfigurationManagerSpiException(BACKUP_FAILURE, new AccessDeniedException(
                        "/security/backups/ap-truststore.p12.backup-2026-10-05_10_00_00.000-1.pending")),
                        "Could not backup file [/security/ap-truststore.p12] to [/security/backups]: access denied"
                                + " [/security/backups/ap-truststore.p12.backup-2026-10-05_10_00_00.000-1.pending]"),
                new Failure(backupDirectoryStep(new NoSuchFileException("/security/backups")),
                        "Could not create backup directory [/security/backups]"))) {

            ResponseEntity<ErrorRO> answer = resource.handleCryptoException(
                    new CryptoException(REPLACEMENT_FAILURE, failure.underTheTop()));

            assertEquals(HttpStatus.BAD_REQUEST, answer.getStatusCode());
            assertEquals(failure.answer(), answer.getBody().getMessage());
        }
    }

    @Test
    void aRootThatIsNotAFilesystemFailureAnswersItsOwnMessage() {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EXCEPTIONS_REST_ENABLE)).thenReturn(true);

        ResponseEntity<ErrorRO> answer = resource.handleCryptoException(new CryptoException(
                REPLACEMENT_FAILURE, new IllegalStateException("the store is not a keystore")));

        assertEquals(HttpStatus.BAD_REQUEST, answer.getStatusCode());
        assertEquals("the store is not a keystore", answer.getBody().getMessage());
    }

    /** The composed answer names paths, so it reaches no client the operator configured not to see details. */
    @Test
    void aFilesystemRootStaysHiddenWhenErrorDetailsAreHidden() {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EXCEPTIONS_REST_ENABLE)).thenReturn(false);

        ResponseEntity<ErrorRO> answer = resource.handleCryptoException(new CryptoException(
                REPLACEMENT_FAILURE, backupDirectoryStep(new AccessDeniedException("/security/backups"))));

        assertEquals(HttpStatus.BAD_REQUEST, answer.getStatusCode());
        assertEquals("A server error occurred", answer.getBody().getMessage());
    }

    private static DomibusConfigurationManagerSpiException backupDirectoryStep(IOException root) {
        return new DomibusConfigurationManagerSpiException(BACKUP_FAILURE,
                new IOException("Could not create backup directory", root));
    }

    /** Carries the store name the handlers read and the error service the bad-request answer goes through. */
    private static final class TestTruststoreResource extends TruststoreResourceBase {

        private TestTruststoreResource(ErrorHandlerService errorHandlerService) {
            super(null, errorHandlerService, null, null, null, null, null, null, null, null);
        }

        @Override
        protected String getStoreName() {
            return STORE_NAME;
        }

        @Override
        protected List<ValidationIssue> doUploadStore(KeyStoreContentInfo storeInfo) {
            return Collections.emptyList();
        }

        @Override
        protected KeyStoreContentInfo getTrustStoreContent() {
            return null;
        }

        @Override
        protected List<TrustStoreEntry> doGetStoreEntries() {
            return Collections.emptyList();
        }

        @Override
        protected boolean doAddCertificate(String alias, byte[] fileContent) {
            return false;
        }

        @Override
        protected boolean doRemoveCertificate(String alias) {
            return false;
        }
    }
}
