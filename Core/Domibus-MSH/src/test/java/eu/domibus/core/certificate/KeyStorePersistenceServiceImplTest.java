package eu.domibus.core.certificate;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyChangeException;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.HarmonyPropertyLockedException.Reason;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.configuration.spi.DomibusResourceNotFoundException;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.crypto.TruststoreDao;
import eu.domibus.core.crypto.TruststoreEntity;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.property.HarmonyConfigurationLockResolver;
import eu.domibus.core.util.backup.BackupService;
import eu.domibus.core.util.backup.BackupService.BackupOutcome;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;

import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class KeyStorePersistenceServiceImplTest {

    @InjectMocks
    @Spy
    KeyStorePersistenceServiceImpl keyStorePersistenceService;

    @Mock
    CertificateHelper certificateHelper;

    @Mock
    TruststoreDao truststoreDao;

    @Mock
    PasswordDecryptionService passwordDecryptionService;

    @Mock
    DomainContextProvider domainContextProvider;

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    DomibusRawPropertyProvider domibusRawPropertyProvider;

    @Mock
    BackupService backupService;

    @Mock
    HarmonyConfigurationLockResolver harmonyConfigurationLockResolver;

    @Mock
    HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;

    @TempDir
    Path tempDir;

    @Mock
    KeyStoreContentInfo contentInfo;

    @Mock
    KeystorePersistenceInfo persistenceInfo;

    private static final String PASSWORD_PROPERTY = "domibus.security.truststore.password";

    private static final String TRUSTSTORE_NAME = "domibus.truststore";

    @BeforeEach
    public void setUp() {
        // Baseline: the upload agrees with every configured coordinate (file name, type and
        // password). Each test overrides exactly the coordinates its scenario changes.
        lenient().when(persistenceInfo.getFileLocation()).thenReturn("/security/truststore.p12");
        lenient().when(persistenceInfo.getType()).thenReturn("PKCS12");
        lenient().when(persistenceInfo.getPassword()).thenReturn("configured-password");
        lenient().when(contentInfo.getFileName()).thenReturn("truststore.p12");
        lenient().when(contentInfo.getType()).thenReturn("PKCS12");
        lenient().when(contentInfo.getPassword()).thenReturn("configured-password");
        // the destinations of these cases are the application's own stores unless a case says otherwise
        lenient().when(harmonyTlsResourceAuthority.authorizeStoreWrite(anyString(), any()))
                .thenAnswer(write -> write.getArgument(0, String.class));
    }

    private static HarmonyPropertyLockedException platformRefusal(String destination) {
        return new HarmonyPropertyLockedException(Reason.PLATFORM_RESOURCE, destination, "PLATFORM",
                "HARMONY_TLS_TRUSTSTORE_PATH", "refused");
    }

    @Test
    public void saveStore_refusesARenamedUploadOntoAConnectorStoreBeforeAnyDiskWrite() {
        when(contentInfo.getFileName()).thenReturn("tls-truststore.p12");
        when(contentInfo.getContent()).thenReturn("the-store".getBytes());
        when(persistenceInfo.getFileLocationPropertyName()).thenReturn("domibus.security.truststore.location");
        when(harmonyTlsResourceAuthority.authorizeStoreWrite(eq("/security/tls-truststore.p12"), any()))
                .thenThrow(platformRefusal("/security/tls-truststore.p12"));

        HarmonyPropertyLockedException refusal = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> keyStorePersistenceService.saveStore(contentInfo, persistenceInfo));

        Assertions.assertEquals(Reason.PLATFORM_RESOURCE, refusal.getReason());
        Assertions.assertEquals("HARMONY_TLS_TRUSTSTORE_PATH", refusal.getLockedByVariable());
        // the association is judged before the content, and nothing is written or updated
        InOrder order = inOrder(harmonyTlsResourceAuthority);
        order.verify(harmonyTlsResourceAuthority).requireCoherentAssociation(any(),
                eq("domibus.security.truststore.location"), eq("/security/tls-truststore.p12"));
        order.verify(harmonyTlsResourceAuthority).authorizeStoreWrite(eq("/security/tls-truststore.p12"), any());
        verify(keyStorePersistenceService, never()).doSaveStore(any(), anyString(), any());
        verify(backupService, never()).backupFile(anyString(), anyString());
        verify(persistenceInfo, never()).updateFileLocation(anyString());
    }

    @Test
    public void saveStore_refusesAFirstCreationOntoAConnectorPathBeforeAnyDiskWrite() {
        when(persistenceInfo.getFileLocation()).thenReturn("/security/tls-truststore.p12");
        when(harmonyTlsResourceAuthority.authorizeStoreWrite(eq("/security/tls-truststore.p12"), any()))
                .thenThrow(platformRefusal("/security/tls-truststore.p12"));

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> keyStorePersistenceService.saveStore("the-store".getBytes(), persistenceInfo));

        verify(keyStorePersistenceService, never()).doSaveStore(any(), anyString(), any());
        verify(backupService, never()).backupFile(anyString(), anyString());
    }

    @Test
    public void saveStore_refusesTheKeyStoreFrontBeforeTheWriteWhenTheAuthorizationRefuses() throws Exception {
        KeyStore store = KeyStore.getInstance("pkcs12");
        store.load(null, null);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(passwordDecryptionService.decryptPropertyIfEncrypted(any(), anyString(), anyString())).thenReturn("configured-password");
        when(harmonyTlsResourceAuthority.authorizeStoreWrite(eq("/security/truststore.p12"), any()))
                .thenThrow(platformRefusal("/security/truststore.p12"));

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> keyStorePersistenceService.saveStore(store, persistenceInfo));

        verify(keyStorePersistenceService, never()).doSaveStore(any(), anyString(), any());
    }

    @Test
    public void saveStore_writesAnAuthorizedConnectorDestinationOnTheRealPathAndLeavesTheLinkInPlace() throws Exception {
        Path real = tempDir.resolve("tls-truststore.p12");
        Files.write(real, "previous".getBytes());
        Path link = Files.createSymbolicLink(tempDir.resolve("shared.p12"), real);
        when(persistenceInfo.getFileLocation()).thenReturn(link.toString());
        when(harmonyTlsResourceAuthority.authorizeStoreWrite(eq(link.toString()), any())).thenReturn(real.toString());
        doAnswer(write -> {
            Files.write(Paths.get(write.getArgument(1, String.class)), write.getArgument(0, byte[].class));
            return null;
        }).when(keyStorePersistenceService).doSaveStore(any(), anyString(), any());

        keyStorePersistenceService.saveStore("the-store".getBytes(), persistenceInfo);

        verify(keyStorePersistenceService).doSaveStore(aryEq("the-store".getBytes()), eq(real.toString()), eq(persistenceInfo));
        Assertions.assertTrue(Files.isSymbolicLink(link));
        Assertions.assertEquals(real, Files.readSymbolicLink(link));
        Assertions.assertArrayEquals("the-store".getBytes(), Files.readAllBytes(real));
    }

    @Test
    public void saveStore_writesTheThreeFrontsWhereTheAuthorityAnswersAndJudgesNoAssociationWithoutARename() throws Exception {
        KeyStore store = KeyStore.getInstance("pkcs12");
        store.load(null, null);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(passwordDecryptionService.decryptPropertyIfEncrypted(any(), anyString(), anyString())).thenReturn("configured-password");
        when(contentInfo.getContent()).thenReturn("the-store".getBytes());
        doNothing().when(keyStorePersistenceService).doSaveStore(any(), anyString(), any());

        keyStorePersistenceService.saveStore(contentInfo, persistenceInfo);
        keyStorePersistenceService.saveStore("the-store".getBytes(), persistenceInfo);
        keyStorePersistenceService.saveStore(store, persistenceInfo);

        verify(keyStorePersistenceService, times(3)).doSaveStore(any(), eq("/security/truststore.p12"), eq(persistenceInfo));
        verify(harmonyTlsResourceAuthority, times(3)).authorizeStoreWrite(eq("/security/truststore.p12"), any());
        verify(harmonyTlsResourceAuthority, never()).requireCoherentAssociation(any(), anyString(), anyString());
    }

    @Test
    public void saveStore_refusesAPasswordChangingUploadOnALockedPasswordBeforeAnyDiskWrite() {
        Domain contextDomain = new Domain("blue", "Blue");
        when(domainContextProvider.getCurrentDomainSafely()).thenReturn(contextDomain);
        when(contentInfo.getPassword()).thenReturn("new-password");
        when(persistenceInfo.getPasswordPropertyName()).thenReturn(PASSWORD_PROPERTY);
        doThrow(new HarmonyPropertyLockedException(PASSWORD_PROPERTY, "OPERATOR", "HARMONY_IDENTITY_TRUSTSTORE_PASSWORD", Reason.DECLARED, null))
                .when(harmonyConfigurationLockResolver).refuseWhenLocked(contextDomain, PASSWORD_PROPERTY);

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> keyStorePersistenceService.saveStore(contentInfo, persistenceInfo));

        verify(harmonyConfigurationLockResolver).refuseWhenLocked(contextDomain, PASSWORD_PROPERTY);
        // neither the disk nor any property was touched, so nothing is left half applied
        verify(keyStorePersistenceService, never()).doSaveStore(any(), anyString(), any());
        verify(backupService, never()).backupFile(anyString(), anyString());
        verify(persistenceInfo, never()).updatePassword(anyString());
    }

    @Test
    public void saveStore_passesAContentOnlyUploadUnderALockedPassword() {
        // same file name, type and password: the upload changes content only
        when(contentInfo.getPassword()).thenReturn("configured-password");
        doNothing().when(keyStorePersistenceService).doSaveStore(any(), anyString(), any());

        keyStorePersistenceService.saveStore(contentInfo, persistenceInfo);

        // an unchanged coordinate is never written back, so the lock is never consulted for it
        verify(harmonyConfigurationLockResolver, never()).refuseWhenLocked(any(), anyString());
        verify(keyStorePersistenceService, times(1)).doSaveStore(any(), anyString(), any());
        verify(persistenceInfo, never()).updatePassword(anyString());
    }

    @Test
    public void saveStore_updatesAChangedUnlockedPassword() {
        when(contentInfo.getPassword()).thenReturn("new-password");
        when(persistenceInfo.getPasswordPropertyName()).thenReturn(PASSWORD_PROPERTY);
        doNothing().when(keyStorePersistenceService).doSaveStore(any(), anyString(), any());

        keyStorePersistenceService.saveStore(contentInfo, persistenceInfo);

        InOrder order = inOrder(harmonyConfigurationLockResolver, persistenceInfo);
        order.verify(harmonyConfigurationLockResolver).refuseWhenLocked(null, PASSWORD_PROPERTY);
        order.verify(persistenceInfo).updatePassword("new-password");
    }

    /**
     * The mechanism cannot tell a failure before the row's commit from one after it, so the answer
     * is the conservative diagnosis: the store was replaced, the password is unconfirmed, nothing
     * is written back and no backup is promised.
     */
    @Test
    public void saveStore_aPasswordWriteThatRaisesAfterThePublishedStoreAnswersTheUnconfirmedDiagnosisWithoutWritingBack() {
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(contentInfo.getPassword()).thenReturn("new-password");
        when(persistenceInfo.getPasswordPropertyName()).thenReturn(PASSWORD_PROPERTY);
        doNothing().when(keyStorePersistenceService).doSaveStore(any(), anyString(), any());
        IllegalStateException rowWriteFailure = new IllegalStateException("the database went away");
        doThrow(rowWriteFailure).when(persistenceInfo).updatePassword("new-password");

        CryptoException answer = Assertions.assertThrows(CryptoException.class,
                () -> keyStorePersistenceService.saveStore(contentInfo, persistenceInfo));

        Assertions.assertTrue(answer.getMessage().endsWith("The store [domibus.truststore] was replaced and its password"
                + " could not be confirmed as recorded. Check which password opens the store on disk before another write."),
                answer.getMessage());
        Assertions.assertFalse(answer.getMessage().contains("backup"), "no backup is promised");
        Assertions.assertNull(answer.getCause(), "the store pages answer the root cause, so the diagnosis must be the root");
        Assertions.assertArrayEquals(new Throwable[]{rowWriteFailure}, answer.getSuppressed());
        verify(keyStorePersistenceService, times(1)).doSaveStore(any(), anyString(), any());
        verify(persistenceInfo, times(1)).updatePassword(anyString());
        verify(domibusPropertyProvider, never()).setProperty(anyString(), anyString());
    }

    /**
     * The one state the funnel does establish is named: the rejected change was undone and the
     * previous password serves.
     */
    @Test
    public void saveStore_aRejectedPasswordWriteThatRestoredThePreviousValueSaysSo() {
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(contentInfo.getPassword()).thenReturn("new-password");
        when(persistenceInfo.getPasswordPropertyName()).thenReturn(PASSWORD_PROPERTY);
        doNothing().when(keyStorePersistenceService).doSaveStore(any(), anyString(), any());
        HarmonyPropertyChangeException rejection = new HarmonyPropertyChangeException(PASSWORD_PROPERTY, null,
                HarmonyPropertyChangeException.Outcome.RESTORED, new DomibusPropertyException("a listener rejected the change"));
        doThrow(rejection).when(persistenceInfo).updatePassword("new-password");

        CryptoException answer = Assertions.assertThrows(CryptoException.class,
                () -> keyStorePersistenceService.saveStore(contentInfo, persistenceInfo));

        Assertions.assertTrue(answer.getMessage().contains("the previous password is back in place"), answer.getMessage());
        Assertions.assertNull(answer.getCause(), "the store pages answer the root cause, so the sentence must be the root");
        Assertions.assertArrayEquals(new Throwable[]{rejection}, answer.getSuppressed());
        verify(persistenceInfo, times(1)).updatePassword(anyString());
    }

    @Test
    public void saveStore_refusesAFileRenamingUploadOnALockedLocationBeforeAnyDiskWrite() {
        // only the file name differs from the configured coordinates: the pre-flight refuses at
        // the location check, before any other coordinate is even read
        when(contentInfo.getFileName()).thenReturn("renamed-truststore.p12");
        when(persistenceInfo.getFileLocationPropertyName()).thenReturn("domibus.security.truststore.location");
        doThrow(new HarmonyPropertyLockedException("domibus.security.truststore.location", "OPERATOR",
                "HARMONY_IDENTITY_TRUSTSTORE_PATH", Reason.DECLARED, null))
                .when(harmonyConfigurationLockResolver).refuseWhenLocked(null, "domibus.security.truststore.location");

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> keyStorePersistenceService.saveStore(contentInfo, persistenceInfo));

        verify(harmonyConfigurationLockResolver).refuseWhenLocked(null, "domibus.security.truststore.location");
        verify(keyStorePersistenceService, never()).doSaveStore(any(), anyString(), any());
        verify(persistenceInfo, never()).updateFileLocation(anyString());
    }

    /** The effective values, which the admission confirmed before any reader opened a store. */
    @Test
    public void identityStorePasswordsAreReadThroughThePropertyProvider() {
        when(domibusPropertyProvider.getProperty("domibus.security.truststore.password")).thenReturn("truststore-password");
        when(domibusPropertyProvider.getProperty("domibus.security.keystore.password")).thenReturn("keystore-password");
        when(domibusPropertyProvider.getProperty("domibus.security.key.private.password")).thenReturn("key-entry-password");

        Assertions.assertEquals("truststore-password",
                keyStorePersistenceService.getTrustStorePersistenceInfo().getPassword());
        Assertions.assertEquals("keystore-password",
                keyStorePersistenceService.getKeyStorePersistenceInfo().getPassword());
        Assertions.assertEquals("key-entry-password",
                keyStorePersistenceService.getKeyStorePersistenceInfo().getKeyEntryPassword());
        // the raw representation is not what opens a store: the provider's effective value is
        verify(domibusRawPropertyProvider, never()).getRawPropertyValue(anyString());
    }

    /** The console re-key writes through the provider's property write funnel. */
    @Test
    public void anIdentityPasswordChangeIsWrittenThroughThePropertyProvider() {
        keyStorePersistenceService.getKeyStorePersistenceInfo().updatePassword("new-password");
        keyStorePersistenceService.getTrustStorePersistenceInfo().updatePassword("new-password");

        verify(domibusPropertyProvider).setProperty("domibus.security.keystore.password", "new-password");
        verify(domibusPropertyProvider).setProperty("domibus.security.truststore.password", "new-password");
    }

    /**
     * Anything that prints a persistence info prints this, so it says whether a password is
     * configured and never which one.
     */
    @Test
    public void anIdentityInfoNeverRendersItsPassword() {
        // the rendering reads the other coordinates through the same call: those answer null here
        lenient().when(domibusPropertyProvider.getProperty("domibus.security.keystore.password")).thenReturn("keystore-password");
        lenient().when(domibusPropertyProvider.getProperty("domibus.security.truststore.password")).thenReturn(null);

        String keyStoreRendered = keyStorePersistenceService.getKeyStorePersistenceInfo().toString();
        String trustStoreRendered = keyStorePersistenceService.getTrustStorePersistenceInfo().toString();

        Assertions.assertFalse(keyStoreRendered.contains("keystore-password"));
        Assertions.assertTrue(keyStoreRendered.endsWith("password set"));
        Assertions.assertTrue(trustStoreRendered.endsWith("no password"));
    }

    /**
     * What the backup found is what decides the write, and the four answers it can produce are the
     * four this store operation distinguishes. Two of them write, and the other two write nothing
     * at all: a store no recoverable copy protects is not overwritten, whether the backup failed or
     * answered something this code does not recognise.
     */
    private MockedStatic<DomibusConfigurationManagerSpiProvider> providerAnswering(DomibusConfigurationManagerSpi provider) {
        MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup =
                mockStatic(DomibusConfigurationManagerSpiProvider.class);
        spiLookup.when(DomibusConfigurationManagerSpiProvider::getConfigurationProvider).thenReturn(provider);
        return spiLookup;
    }

    @Test
    public void aBackedUpStoreIsReplaced() {
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(backupService.backupFile(anyString(), anyString())).thenReturn(BackupOutcome.BACKED_UP);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(provider)) {
            keyStorePersistenceService.doSaveStore("the-store".getBytes(), "/security/truststore.p12", persistenceInfo);
        }

        verify(provider, times(1)).storeResource(any());
        verify(provider, never()).createResource(any());
    }

    @Test
    public void aStoreWithNoOriginalToProtectIsCreated() {
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(backupService.backupFile(anyString(), anyString())).thenReturn(BackupOutcome.NO_ORIGINAL);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(provider)) {
            keyStorePersistenceService.doSaveStore("the-store".getBytes(), "/security/truststore.p12", persistenceInfo);
        }

        verify(provider, times(1)).createResource(any());
        verify(provider, never()).storeResource(any());
    }

    @Test
    public void aFailedBackupWritesNothing() {
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        DomibusCoreException backupFailure = new DomibusCoreException("the original could not be read");
        when(backupService.backupFile(anyString(), anyString())).thenThrow(backupFailure);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(provider)) {
            CryptoException refusal = Assertions.assertThrows(CryptoException.class,
                    () -> keyStorePersistenceService.doSaveStore("the-store".getBytes(), "/security/truststore.p12", persistenceInfo));
            Assertions.assertSame(backupFailure, refusal.getCause());
        }

        verifyNoInteractions(provider);
    }

    @Test
    public void aDeliveryRefusalRaisedByTheBackupLeavesAsItselfAndWritesNothing() {
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        HarmonyImmutableDeliveryException deliveryRefusal = new HarmonyImmutableDeliveryException(
                Paths.get("/security/truststore.p12"), DeliveryShape.READ_ONLY_DELIVERY,
                new IOException("Read-only file system"));
        when(backupService.backupFile(anyString(), anyString())).thenThrow(deliveryRefusal);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(provider)) {
            HarmonyImmutableDeliveryException refusal = Assertions.assertThrows(HarmonyImmutableDeliveryException.class,
                    () -> keyStorePersistenceService.doSaveStore("the-store".getBytes(), "/security/truststore.p12", persistenceInfo));
            Assertions.assertSame(deliveryRefusal, refusal);
        }

        verifyNoInteractions(provider);
    }

    @Test
    public void aBackupOutcomeThisCodeDoesNotRecogniseWritesNothing() {
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(backupService.backupFile(anyString(), anyString())).thenReturn(null);

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(provider)) {
            Assertions.assertThrows(CryptoException.class,
                    () -> keyStorePersistenceService.doSaveStore("the-store".getBytes(), "/security/truststore.p12", persistenceInfo));
        }

        verifyNoInteractions(provider);
    }

    /**
     * A store that cannot be read is refused as a certificate error that keeps what the read
     * raised as its cause, so the reason the file could not be read reaches whoever handles the
     * refusal. The refusal precedes the password's decryption and the content's construction, and
     * nothing is written.
     */
    @Test
    public void loadStore_keepsTheProviderFailureAsTheCauseOfTheReadRefusal() {
        IOException readFailure = new IOException("Permission denied");
        DomibusConfigurationManagerSpiException providerFailure = new DomibusConfigurationManagerSpiException(
                "Could not get the contents for file [/security/truststore.p12]", readFailure);
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(provider.getResource("/security/truststore.p12", TRUSTSTORE_NAME)).thenThrow(providerFailure);

        DomibusCertificateException refusal = assertLoadIsRefusedAsAStoreReadError(provider);

        Assertions.assertSame(providerFailure, refusal.getCause());
        Assertions.assertSame(readFailure, refusal.getCause().getCause());
        verifyTheRefusalPrecededTheContentAndWroteNothing(provider);
    }

    @Test
    public void loadStore_keepsTheResourceReadFailureAsTheCauseOfTheReadRefusal() {
        IOException streamFailure = new IOException("the stream broke while reading");
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(provider.getResource("/security/truststore.p12", TRUSTSTORE_NAME)).thenReturn(truststoreResource(new InputStream() {
            @Override
            public int read() throws IOException {
                throw streamFailure;
            }
        }));

        DomibusCertificateException refusal = assertLoadIsRefusedAsAStoreReadError(provider);

        Throwable resourceFailure = refusal.getCause();
        Assertions.assertNotNull(resourceFailure, "the resource failure kept as the cause");
        Assertions.assertEquals(DomibusCoreException.class, resourceFailure.getClass());
        Assertions.assertEquals(DomibusCoreErrorCode.DOM_001, ((DomibusCoreException) resourceFailure).getError());
        Assertions.assertEquals("[DOM_001]:Could not get the contents of the Domibus resource [domibus.truststore]", resourceFailure.getMessage());
        Assertions.assertSame(streamFailure, resourceFailure.getCause());
        verifyTheRefusalPrecededTheContentAndWroteNothing(provider);
    }

    @Test
    public void loadStore_buildsTheContentInfoFromTheBytesReadAndTheDecryptedPassword() {
        byte[] storeBytes = "the-store".getBytes();
        DomibusConfigurationManagerSpi provider = mock(DomibusConfigurationManagerSpi.class);
        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(provider.getResource("/security/truststore.p12", TRUSTSTORE_NAME)).thenReturn(truststoreResource(new ByteArrayInputStream(storeBytes)));
        when(passwordDecryptionService.decryptPropertyIfEncrypted(isNull(), eq(TRUSTSTORE_NAME + ".password"), eq("configured-password")))
                .thenReturn("effective-password");
        when(certificateHelper.createStoreContentInfo(eq(TRUSTSTORE_NAME), eq("truststore.p12"), aryEq(storeBytes),
                eq("effective-password"), eq("PKCS12"), eq(false))).thenReturn(contentInfo);

        KeyStoreContentInfo loaded;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(provider)) {
            loaded = keyStorePersistenceService.loadStore(persistenceInfo);
        }

        Assertions.assertSame(contentInfo, loaded);
        verify(provider, never()).storeResource(any());
        verify(provider, never()).createResource(any());
    }

    private DomibusCertificateException assertLoadIsRefusedAsAStoreReadError(DomibusConfigurationManagerSpi provider) {
        DomibusCertificateException refusal;
        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(provider)) {
            refusal = Assertions.assertThrows(DomibusCertificateException.class,
                    () -> keyStorePersistenceService.loadStore(persistenceInfo));
        }
        Assertions.assertEquals(DomibusCertificateException.class, refusal.getClass());
        Assertions.assertEquals(DomibusCoreErrorCode.DOM_005, refusal.getError());
        Assertions.assertEquals("[DOM_005]:Could not read store from [/security/truststore.p12]", refusal.getMessage());
        return refusal;
    }

    private void verifyTheRefusalPrecededTheContentAndWroteNothing(DomibusConfigurationManagerSpi provider) {
        verify(passwordDecryptionService, never()).decryptPropertyIfEncrypted(any(), any(), any());
        verify(certificateHelper, never()).createStoreContentInfo(any(), any(), any(), any(), any(), anyBoolean());
        verify(provider, never()).storeResource(any());
        verify(provider, never()).createResource(any());
        verifyNoInteractions(backupService);
    }

    private static DomibusResource truststoreResource(InputStream content) {
        return new DomibusResource(TRUSTSTORE_NAME, TRUSTSTORE_NAME, "/security/truststore.p12", null, content, null);
    }

    /**
     * The legacy row reconciles by content: a destination holding its bytes consumes the row
     * without a write, and an absent destination has the row published where nothing exists.
     * The two variants prepare independently and the second does not inherit the first's
     * interactions, so neither borrows the other's evidence.
     * <p>
     * What this test proves and what it does not: the DAO is a double, so it shows the deletion is
     * requested, never that a real row survives a transaction. That belongs to the integration
     * tests.
     */
    @Test
    public void theLegacyRowIsConsumedByEqualityWithoutAWriteAndPublishedWhereNothingExists() {
        byte[] legacyBytes = "the-legacy-store".getBytes();
        TruststoreEntity row = new TruststoreEntity();
        row.setName(TRUSTSTORE_NAME);
        row.setContent(legacyBytes);

        when(persistenceInfo.getName()).thenReturn(TRUSTSTORE_NAME);
        when(truststoreDao.findByNameSafely(TRUSTSTORE_NAME)).thenReturn(row);
        when(passwordDecryptionService.decryptPropertyIfEncrypted(isNull(), eq(TRUSTSTORE_NAME + ".password"), eq("configured-password")))
                .thenReturn("effective-password");
        when(certificateHelper.createStoreContentInfo(eq(TRUSTSTORE_NAME), eq("truststore.p12"), eq(legacyBytes),
                eq("effective-password"), eq("PKCS12"), eq(false))).thenReturn(contentInfo);
        when(contentInfo.loadKeyStore()).thenReturn(mock(KeyStore.class));

        // equality: the destination already holds exactly those bytes
        DomibusConfigurationManagerSpi equalDestination = mock(DomibusConfigurationManagerSpi.class);
        when(equalDestination.getResource(anyString(), anyString())).thenReturn(
                new DomibusResource(TRUSTSTORE_NAME, TRUSTSTORE_NAME, "/security/truststore.p12", null,
                        new ByteArrayInputStream(legacyBytes), null));

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(equalDestination)) {
            keyStorePersistenceService.saveStoreFromDBToDisk(persistenceInfo);
        }

        // the material was opened under the effective credential, never the row's own
        verify(contentInfo, times(1)).loadKeyStore();
        verify(truststoreDao, times(1)).delete(row);
        verify(equalDestination, never()).storeResource(any());
        verify(equalDestination, never()).createResource(any());
        verifyNoInteractions(backupService);

        // the second variant starts from a clean record, so what it asserts is its own
        clearInvocations(truststoreDao, contentInfo);

        // absence: only the acquisition may report it, and the row is published through the
        // creating write, which refuses a name that appeared since the observation
        DomibusConfigurationManagerSpi absentDestination = mock(DomibusConfigurationManagerSpi.class);
        when(absentDestination.getResource(anyString(), anyString()))
                .thenThrow(new DomibusResourceNotFoundException("nothing at /security/truststore.p12"));

        try (MockedStatic<DomibusConfigurationManagerSpiProvider> spiLookup = providerAnswering(absentDestination)) {
            keyStorePersistenceService.saveStoreFromDBToDisk(persistenceInfo);
        }

        verify(contentInfo, times(1)).loadKeyStore();
        verify(absentDestination, times(1)).createResource(any());
        verify(absentDestination, never()).storeResource(any());
        verify(truststoreDao, times(1)).delete(row);
        verifyNoInteractions(backupService);
    }

}
