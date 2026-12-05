package eu.domibus.core.property.encryption;

import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.api.property.encryption.PasswordEncryptionContext;
import eu.domibus.api.property.encryption.PasswordEncryptionSecret;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile.KeyMaterial;
import eu.domibus.core.property.store.HarmonyStoredPropertyDao;
import eu.domibus.core.util.EncryptionUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.NoResultException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.Base64;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyEncryptionKeyFileTest {

    // 32 = the AES-256 key bytes the upstream generator appends after the initialization vector
    private static final int KEY_CONTENT_LENGTH = EncryptionUtilImpl.INIT_VECTOR_LENGTH + 32;

    @TempDir
    Path tempDir;

    @Mock
    ObjectProvider<PasswordEncryptionContextFactory> contextFactoryProvider;

    @Mock
    PasswordEncryptionContextFactory contextFactory;

    @Mock
    PasswordEncryptionContext encryptionContext;

    @Mock
    HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    @Mock
    DomainContextProvider domainContextProvider;

    @Mock
    DBSynchronizationHelper dbSynchronizationHelper;

    @Mock
    PlatformTransactionManager transactionManager;

    /**
     * The creation unit runs inside a transaction of its own. A transaction manager double is all
     * it takes for the template to run its callback here, which keeps the arm's own ordering, its
     * lock and its guard read exactly as production runs them.
     */
    private HarmonyEncryptionKeyFile keyFileHome() {
        return new HarmonyEncryptionKeyFile(contextFactoryProvider, domainContextProvider,
                dbSynchronizationHelper, harmonyStoredPropertyDao, transactionManager);
    }

    private Path liveKeyFile() {
        return tempDir.resolve("encrypted.key");
    }

    private byte[] keyContent(Path keyFile) throws IOException {
        return Base64.getDecoder().decode(Files.readString(keyFile, StandardCharsets.UTF_8));
    }

    /**
     * The key the gate creates is the one the encryption DAO reads: its file splits into the
     * initialization vector and the key the upstream cipher takes, and a value encrypted under them
     * decrypts back unchanged.
     */
    @Test
    void theCreatedKeyIsReadByTheEncryptionDaoAndRoundTripsAValue() {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(false);

        PasswordEncryptionSecret secret;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(liveKeyFile().toString());
            secret = new PasswordEncryptionDaoImpl().getSecret(liveKeyFile().toString());
        }

        assertEquals(EncryptionUtilImpl.INIT_VECTOR_LENGTH, secret.getInitVector().length);
        assertEquals(KEY_CONTENT_LENGTH - EncryptionUtilImpl.INIT_VECTOR_LENGTH, secret.getSecretKey().length);
        EncryptionUtilImpl crypto = new EncryptionUtilImpl();
        String plaintext = "  ENC(literal) \u00e9 ${unchanged}  ";
        byte[] cipherText = crypto.encrypt(plaintext.getBytes(StandardCharsets.UTF_8),
                crypto.getSecretKey(secret.getSecretKey()), crypto.getSecretKeySpec(secret.getInitVector()));
        assertEquals(plaintext, crypto.decrypt(cipherText,
                crypto.getSecretKey(secret.getSecretKey()), crypto.getSecretKeySpec(secret.getInitVector())));
    }

    /**
     * The gate reaches the configuration SPI through its static provider, whose lazy
     * initialization depends on JVM-global state (the configured Domibus location). Intercepting
     * the static lookup keeps every gate arm hermetic regardless of test order, while existence
     * still answers from the real files this class lays out.
     */
    private MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookupAnsweringRealFiles() {
        DomibusConfigurationManagerSpi existenceProbe = mock(DomibusConfigurationManagerSpi.class);
        when(existenceProbe.exists(anyString()))
                .thenAnswer(invocation -> Files.exists(Path.of(invocation.getArgument(0, String.class))));
        // the encryption DAO's read of the same files, which only the round-trip case reaches
        lenient().when(existenceProbe.getResource(anyString(), anyString()))
                .thenAnswer(invocation -> {
                    String location = invocation.getArgument(0, String.class);
                    return new DomibusResource(location, null, location, null,
                            Files.newInputStream(Path.of(location)), null);
                });
        MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup =
                mockStatic(DomibusConfigurationManagerSpiProvider.class);
        spiLookup.when(DomibusConfigurationManagerSpiProvider::getConfigurationProvider).thenReturn(existenceProbe);
        return spiLookup;
    }

    @Test
    void provisionProceedsWhenTheKeyExists() throws IOException {
        Files.writeString(liveKeyFile(), "existing-key-material");

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(liveKeyFile().toString());
        }

        assertEquals("existing-key-material", Files.readString(liveKeyFile()));
        verifyNoInteractions(harmonyStoredPropertyDao);
    }

    @Test
    void aPresentSideFileRefusesNamingItAndTheRerunWithoutTouchingTheKey() throws IOException {
        Files.writeString(liveKeyFile(), "live-key-material");
        Path sideFile = liveKeyFile().resolveSibling(liveKeyFile().getFileName() + ".new");
        Files.writeString(sideFile, "pending-rotation-key");

        HarmonyEncryptionKeyException refusal;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            refusal = assertThrows(HarmonyEncryptionKeyException.class,
                    () -> keyFileHome().provision(liveKeyFile().toString()));
        }

        assertTrue(refusal.getMessage().contains(sideFile.toString()));
        assertTrue(refusal.getMessage().contains("harmony-rotate-encryption-key"));
        assertEquals("live-key-material", Files.readString(liveKeyFile()));
        assertEquals("pending-rotation-key", Files.readString(sideFile));
        verifyNoInteractions(harmonyStoredPropertyDao, dbSynchronizationHelper, transactionManager);
    }

    @Test
    void theRotationPrimitivesRoundTripAKeyTheCreationWrote() throws IOException {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(false);
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(liveKeyFile().toString());
            KeyMaterial live = KeyMaterial.readFrom(liveKeyFile());
            EncryptionUtilImpl crypto = new EncryptionUtilImpl();
            String plaintext = "  ENC(literal) \u00e9 ${unchanged}  ";
            byte[] ciphertext = crypto.encrypt(plaintext.getBytes(StandardCharsets.UTF_8), live.key(), live.spec());
            assertEquals(plaintext, crypto.decrypt(ciphertext, live.key(), live.spec()));

            Path sideFile = HarmonyEncryptionKeyFile.sideFile(liveKeyFile());
            KeyMaterial settled = HarmonyEncryptionKeyFile.settleRotationKey(sideFile);
            byte[] sideBefore = Files.readAllBytes(sideFile);
            KeyMaterial reused = HarmonyEncryptionKeyFile.settleRotationKey(sideFile);
            assertArrayEquals(settled.key().getEncoded(), reused.key().getEncoded());
            assertArrayEquals(settled.spec().getIV(), reused.spec().getIV());
            assertArrayEquals(sideBefore, Files.readAllBytes(sideFile));
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    Files.getPosixFilePermissions(sideFile));

            HarmonyEncryptionKeyFile.publishRotationKey(sideFile, liveKeyFile());
            assertFalse(Files.exists(sideFile));
            assertArrayEquals(sideBefore, Files.readAllBytes(liveKeyFile()));
            PasswordEncryptionSecret nativeSecret = new PasswordEncryptionDaoImpl().getSecret(liveKeyFile().toString());
            assertArrayEquals(settled.key().getEncoded(), nativeSecret.getSecretKey());
            assertArrayEquals(settled.spec().getIV(), nativeSecret.getInitVector());
        }
    }

    @Test
    void provisionRefusesWhenTheKeyIsAbsentButEncryptedStoreValuesExist() {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(true);

        DomibusCoreException refusal;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            refusal = assertThrows(DomibusCoreException.class,
                    () -> keyFileHome().provision(liveKeyFile().toString()));
        }

        // the remediation names the key path and the restore action, never suggests regeneration
        assertTrue(refusal.getMessage().contains(liveKeyFile().toString()));
        assertTrue(refusal.getMessage().contains("Restore the key file"));
        assertFalse(Files.exists(liveKeyFile()));
    }

    /**
     * The creation arm lands the key through the atomic primitive: concurrent creators on a shared
     * security volume then see either no key or a complete one, never the truncated prefix a
     * write-in-place would expose. The key is a secret and lands owner-only, like the password
     * files beside it.
     */
    @Test
    void provisionCreatesTheKeyAtomicallyAndOwnerOnlyWhenNothingIsEncrypted() throws IOException {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(false);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(liveKeyFile().toString());
        }

        assertEquals(KEY_CONTENT_LENGTH, keyContent(liveKeyFile()).length);
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(liveKeyFile()));
        try (Stream<Path> files = Files.list(tempDir)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void provisionAtConfiguredLocationResolvesTheGlobalContextLocation() throws IOException {
        Files.writeString(liveKeyFile(), "existing-key-material");
        when(contextFactoryProvider.getObject()).thenReturn(contextFactory);
        when(contextFactory.getPasswordEncryptionContext(null)).thenReturn(encryptionContext);
        when(encryptionContext.getEncryptedKeyLocation()).thenReturn(liveKeyFile().toString());

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provisionAtConfiguredLocation();
        }

        verifyNoInteractions(harmonyStoredPropertyDao);
    }

    @Test
    void twoCreationsSettleDifferentKeysOfTheLayoutLength() throws IOException {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(false);
        Path first = tempDir.resolve("first.key");
        Path second = tempDir.resolve("second.key");

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(first.toString());
            keyFileHome().provision(second.toString());
        }

        assertEquals(KEY_CONTENT_LENGTH, keyContent(first).length);
        assertFalse(Arrays.equals(keyContent(first), keyContent(second)));
    }

    /** One wording for the one situation, wherever it is raised from. */
    @Test
    void theMissingKeyRefusalIsTheSharedWording() {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(true);

        DomibusCoreException refusal;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            refusal = assertThrows(DomibusCoreException.class,
                    () -> keyFileHome().provision(liveKeyFile().toString()));
        }

        assertTrue(refusal.getMessage().contains(liveKeyFile().toString()));
        assertTrue(refusal.getMessage().contains("Restore the key file"));
    }

    /**
     * The guard that decides whether a fresh key is safe is read on the creation unit's own
     * connection, inside its transaction, and not through a facade that would open a second one
     * whose view predates the row this unit holds.
     */
    @Test
    void theEncryptedRowGuardIsReadInsideTheCreationUnit() {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(false);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(liveKeyFile().toString());
        }

        InOrder order = inOrder(dbSynchronizationHelper, harmonyStoredPropertyDao);
        order.verify(dbSynchronizationHelper).acquireLock(HarmonyEncryptionKeyFile.KEY_CREATION_LOCK_KEY);
        order.verify(harmonyStoredPropertyDao).hasEncryptedRows();
        assertTrue(Files.exists(liveKeyFile()));
    }

    /**
     * A presence nobody could determine is not an absence. Generating here would write a fresh key
     * over whatever the path holds, which is exactly the material that cannot be recovered.
     */
    @Test
    void anUndeterminedPresenceRefusesWithoutGeneratingAnything() {
        DomibusConfigurationManagerSpi uncertainProbe = mock(DomibusConfigurationManagerSpi.class);
        DomibusConfigurationManagerSpiException uncertainty =
                new DomibusConfigurationManagerSpiException("Could not tell whether there is anything at it");
        when(uncertainProbe.exists(anyString())).thenThrow(uncertainty);

        HarmonyEncryptionKeyException refusal;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup =
                     mockStatic(DomibusConfigurationManagerSpiProvider.class)) {
            spiLookup.when(DomibusConfigurationManagerSpiProvider::getConfigurationProvider).thenReturn(uncertainProbe);
            refusal = assertThrows(HarmonyEncryptionKeyException.class,
                    () -> keyFileHome().provision(liveKeyFile().toString()));
        }

        assertSame(uncertainty, refusal.getCause());
        assertFalse(Files.exists(liveKeyFile()));
        verifyNoInteractions(dbSynchronizationHelper, harmonyStoredPropertyDao);
    }

    /**
     * A peer that finished while this node waited for the row settled the key the whole cluster
     * shares. It is adopted, not overwritten, and the guard is never even consulted, because there
     * is nothing left to decide.
     */
    @Test
    void aKeySettledByAPeerWhileWaitingIsAdoptedAndNotReplaced() throws IOException {
        // the peer's key appears exactly as this node takes the row, which is the last moment a
        // competing creation can still be observed
        doAnswer(invocation -> {
            Files.writeString(liveKeyFile(), "peer-key-material");
            return null;
        }).when(dbSynchronizationHelper).acquireLock(HarmonyEncryptionKeyFile.KEY_CREATION_LOCK_KEY);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(liveKeyFile().toString());
        }

        assertEquals("peer-key-material", Files.readString(liveKeyFile()));
        verifyNoInteractions(harmonyStoredPropertyDao);
    }

    /**
     * A row this unit could not take and a guard it could not read are both failures of custody,
     * and neither is permission to settle a key outside the arbitration. The missing row says so in
     * its own words, because a database migrated short of this version has none.
     */
    @Test
    void anArbitrationOrGuardFailureRefusesWithoutGeneratingAnything() {
        doThrow(new NoResultException("no lock row")).when(dbSynchronizationHelper).acquireLock(anyString());

        HarmonyEncryptionKeyException rowRefusal;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            rowRefusal = assertThrows(HarmonyEncryptionKeyException.class,
                    () -> keyFileHome().provision(liveKeyFile().toString()));
        }
        assertTrue(rowRefusal.getMessage().contains(HarmonyEncryptionKeyFile.KEY_CREATION_LOCK_KEY));
        assertFalse(Files.exists(liveKeyFile()));

        doNothing().when(dbSynchronizationHelper).acquireLock(anyString());
        when(harmonyStoredPropertyDao.hasEncryptedRows())
                .thenThrow(new IllegalStateException("the guard could not be read"));

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            assertThrows(HarmonyEncryptionKeyException.class,
                    () -> keyFileHome().provision(liveKeyFile().toString()));
        }
        assertFalse(Files.exists(liveKeyFile()));
    }

    /**
     * The unit runs against the general schema, so the caller's domain is cleared for it and
     * restored exactly afterwards. A caller whose domain came back changed would read its next
     * rows from another tenant.
     */
    @Test
    void theCallersDomainIsClearedForTheUnitAndRestoredExactly() {
        when(harmonyStoredPropertyDao.hasEncryptedRows()).thenReturn(false);
        DomibusLogger callerLog = DomibusLoggerFactory.getLogger(HarmonyEncryptionKeyFileTest.class);
        callerLog.putMDC(DomibusLogger.MDC_DOMAIN, "domain1");
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = spiLookupAnsweringRealFiles()) {
            keyFileHome().provision(liveKeyFile().toString());
        } finally {
            callerLog.removeMDC(DomibusLogger.MDC_DOMAIN);
        }

        InOrder order = inOrder(domainContextProvider);
        order.verify(domainContextProvider).clearCurrentDomain();
        order.verify(domainContextProvider).setCurrentDomain("domain1");
        assertTrue(Files.exists(liveKeyFile()));
    }
}
