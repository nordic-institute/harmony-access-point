package eu.domibus.core.crypto;

import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.certificate.HarmonyStoreMutationCoordinator;
import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.crypto.spi.CryptoSpiException;
import eu.domibus.core.crypto.spi.SameResourceCryptoSpiException;
import eu.domibus.core.crypto.spi.model.KeyStoreContentInfoDTO;
import eu.domibus.core.util.SecurityUtilImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;
import eu.domibus.api.cache.DomibusLocalCacheService;

import java.io.IOException;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_KEYSTORE_NAME;
import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_TRUSTSTORE_NAME;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class DefaultDomainCryptoServiceSpiImplTest {

    @InjectMocks
    @Spy
    DefaultDomainCryptoServiceSpiImpl cryptoService;

    @Mock
    DomibusTaskExecutor domainTaskExecutor;

    @Mock
    HarmonyStoreMutationCoordinator storeMutationCoordinator;

    // the locked task builds a bound method reference on this service, so it is dereferenced
    // before the replacement itself runs
    @Mock
    KeystorePersistenceService keystorePersistenceService;

    @Mock
    DomibusCoreMapper coreMapper;

    @Mock
    CertificateService certificateService;

    @Mock
    CertificateHelper certificateHelper;

    @Mock
    SecurityUtilImpl securityUtil;

    @Mock
    SignalService signalService;

    @Mock
    KeystorePersistenceInfo persistenceInfo;

    @Mock
    DomibusLocalCacheService domibusLocalCacheService;

    @Mock
    DomainCryptoServiceListener listener;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void reloadStore_evictsCacheBeforeSignallingPeers(boolean ofTheKeystore) {
        givenAReloadOfAChangedStore(ofTheKeystore);

        resetTheStore(ofTheKeystore);

        InOrder order = inOrder(storeMutationCoordinator, domibusLocalCacheService, signalService);
        order.verify(storeMutationCoordinator).executeInCallerTransaction(any());
        order.verify(domibusLocalCacheService).clearCache(MultiDomainCryptoServiceImpl.CERT_VALIDATION_BY_ALIAS);
        signalTheStoreUpdate(order.verify(signalService), ofTheKeystore);
        verifyNoInteractions(listener);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void reloadStore_evictsCacheWhenPeerSignallingFails(boolean ofTheKeystore) {
        givenAReloadOfAChangedStore(ofTheKeystore);
        signalTheStoreUpdate(doThrow(new IllegalStateException("the broker is gone")).when(signalService), ofTheKeystore);

        Assertions.assertThrows(CryptoSpiException.class, () -> resetTheStore(ofTheKeystore));

        InOrder order = inOrder(domibusLocalCacheService, signalService);
        order.verify(domibusLocalCacheService).clearCache(MultiDomainCryptoServiceImpl.CERT_VALIDATION_BY_ALIAS);
        signalTheStoreUpdate(order.verify(signalService), ofTheKeystore);
        verifyNoInteractions(listener);
    }

    private void givenAReloadOfAChangedStore(boolean ofTheKeystore) {
        cryptoService.domainCryptoServiceListeners = List.of(listener);
        runTheTaskAdmittingTheCallersTransactionInline();
        when(securityUtil.areKeystoresIdentical(any(), any())).thenReturn(false);
        when(persistenceInfo.getType()).thenReturn("pkcs12");
        when(persistenceInfo.getPassword()).thenReturn("the-password");
        when(certificateService.getStore(persistenceInfo)).thenReturn(emptyStore());
        if (ofTheKeystore) {
            // Keystore validation calls onValidateKeystore. Stub it to isolate reload notifications.
            doReturn(List.of()).when(cryptoService).validateKeyStoreCertificateTypes(any());
            when(persistenceInfo.getName()).thenReturn(DOMIBUS_KEYSTORE_NAME);
            when(keystorePersistenceService.getKeyStorePersistenceInfo()).thenReturn(persistenceInfo);
        } else {
            when(persistenceInfo.getName()).thenReturn(DOMIBUS_TRUSTSTORE_NAME);
            when(keystorePersistenceService.getTrustStorePersistenceInfo()).thenReturn(persistenceInfo);
        }
    }

    private void resetTheStore(boolean ofTheKeystore) {
        if (ofTheKeystore) {
            cryptoService.resetKeyStore();
        } else {
            cryptoService.resetTrustStore();
        }
    }

    /** Names the peer signal of the store on whatever the caller hands in: a verification or a stubbing. */
    private static void signalTheStoreUpdate(SignalService signals, boolean ofTheKeystore) {
        if (ofTheKeystore) {
            signals.signalKeyStoreUpdate(any());
        } else {
            signals.signalTrustStoreUpdate(any());
        }
    }

    @Test
    public void replaceTrustStore_lockRefusalReachesTheCallerUnwrapped() {
        HarmonyPropertyLockedException refusal = new HarmonyPropertyLockedException(
                "domibus.security.truststore.password", "DERIVED", "HARMONY_IDENTITY_TRUSTSTORE_PASSWORD",
                HarmonyPropertyLockedException.Reason.DECLARED, null);
        givenTheLockedOperationFailsWith(refusal);

        HarmonyPropertyLockedException thrown = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> cryptoService.replaceTrustStore(new KeyStoreContentInfoDTO()));

        Assertions.assertSame(refusal, thrown);
    }

    @Test
    public void replaceTrustStore_providerFailureIsRethrownAsItself() {
        CryptoSpiException providerFailure = new CryptoSpiException("could not read the store");
        givenTheLockedOperationFailsWith(providerFailure);

        CryptoSpiException thrown = Assertions.assertThrows(CryptoSpiException.class,
                () -> cryptoService.replaceTrustStore(new KeyStoreContentInfoDTO()));

        Assertions.assertSame(providerFailure, thrown);
    }

    /**
     * Unlike the two refusals above, this one carries a cause of its own: the filesystem failure
     * that produced it. The root-cause test the other arms use looks straight past it and finds
     * that filesystem failure instead, so recognizing this refusal means walking the chain.
     */
    @Test
    public void replaceTrustStore_deliveryRefusalReachesTheCallerUnwrappedDespiteCarryingItsOwnCause() {
        HarmonyImmutableDeliveryException refusal = new HarmonyImmutableDeliveryException(
                Paths.get("/var/lib/harmony-ap/ap-truststore.p12"),
                HarmonyImmutableDeliveryException.DeliveryShape.SINGLE_FILE_MOUNT,
                new IOException("Device or resource busy"));
        givenTheLockedOperationFailsWith(refusal);

        HarmonyImmutableDeliveryException thrown = Assertions.assertThrows(HarmonyImmutableDeliveryException.class,
                () -> cryptoService.replaceTrustStore(new KeyStoreContentInfoDTO()));

        Assertions.assertSame(refusal, thrown);
    }

    @Test
    public void replaceTrustStore_anyOtherFailureBecomesAProviderFailure() {
        IllegalStateException other = new IllegalStateException("something else broke");
        givenTheLockedOperationFailsWith(other);

        CryptoSpiException thrown = Assertions.assertThrows(CryptoSpiException.class,
                () -> cryptoService.replaceTrustStore(new KeyStoreContentInfoDTO()));

        Assertions.assertSame(other, thrown.getCause());
    }

    /**
     * What the provider carries is what failed, not the deepest thing under it. A store that could
     * not be read because a file ended early is a store that could not be read: answering with the
     * end of the file names the symptom and drops the operation that suffered it.
     */
    @Test
    public void replaceTrustStore_theProviderFailureCarriesWhatFailedAndNotItsDeepestCause() {
        IOException deepest = new IOException("stream ended before the store did");
        IllegalStateException other = new IllegalStateException("could not read the store", deepest);
        givenTheLockedOperationFailsWith(other);

        CryptoSpiException thrown = Assertions.assertThrows(CryptoSpiException.class,
                () -> cryptoService.replaceTrustStore(new KeyStoreContentInfoDTO()));

        Assertions.assertSame(other, thrown.getCause());
        Assertions.assertSame(deepest, thrown.getCause().getCause());
    }

    /**
     * The uploader decides whether the store properties on disk may follow the uploaded store. That
     * choice travels in the upload and has to reach the replacement, or an operator who asked for
     * it is answered success while the request is silently dropped.
     */
    @Test
    public void replaceKeyStoreAndGetIssues_carriesTheUploaderChoiceAboutTheStoreProperties() {
        runTheLockedTaskInline();
        doReturn(null).when(cryptoService).replaceStore(any(), any(), any(), anyBoolean(), any(), any(), any(), any(), any());
        KeyStoreContentInfoDTO upload = new KeyStoreContentInfoDTO();
        upload.setAllowChangingDiskStoreProps(true);

        cryptoService.replaceKeyStoreAndGetIssues(upload);

        verify(cryptoService).replaceStore(any(), any(), any(), eq(true), eq(DOMIBUS_KEYSTORE_NAME),
                any(), any(), any(), any());
    }

    /**
     * An upload that keeps the certificates and changes the password is a re-key, not a
     * same-resource refusal: identical content proves nothing about the password, and the
     * persistence layer's password write is the whole point of the upload.
     */
    @Test
    public void replaceStore_identicalContentWithANewPasswordReachesThePersistenceLayer() throws Exception {
        KeyStoreContentInfo contentInfo = givenAnUploadIdenticalToTheCurrentStore();
        when(persistenceInfo.getPassword()).thenReturn("the-old-password");

        cryptoService.replaceStore(new byte[0], "keystore.p12", "the-new-password", true,
                DOMIBUS_KEYSTORE_NAME, () -> persistenceInfo, () -> { }, null, this::emptyStore);

        verify(certificateService).replaceStore(contentInfo, persistenceInfo, false);
    }

    /** The same-resource refusal survives for an upload identical in content and password alike. */
    @Test
    public void replaceStore_identicalContentWithTheSamePasswordStaysASameResourceRefusal() throws Exception {
        givenAnUploadIdenticalToTheCurrentStore();
        lenient().when(persistenceInfo.getPassword()).thenReturn("the-same-password");

        Assertions.assertThrows(SameResourceCryptoSpiException.class,
                () -> cryptoService.replaceStore(new byte[0], "keystore.p12", "the-same-password", true,
                        DOMIBUS_KEYSTORE_NAME, () -> persistenceInfo, () -> { }, null, this::emptyStore));

        verify(certificateService, never()).replaceStore(any(), any(), anyBoolean());
    }

    /** Without the uploader's consent to change the store properties, identical content still refuses. */
    @Test
    public void replaceStore_aNewPasswordWithoutTheUploaderChoiceStaysASameResourceRefusal() throws Exception {
        givenAnUploadIdenticalToTheCurrentStore();
        lenient().when(persistenceInfo.getPassword()).thenReturn("the-old-password");

        Assertions.assertThrows(SameResourceCryptoSpiException.class,
                () -> cryptoService.replaceStore(new byte[0], "keystore.p12", "the-new-password", false,
                        DOMIBUS_KEYSTORE_NAME, () -> persistenceInfo, () -> { }, null, this::emptyStore));
    }

    /**
     * A pure re-key leaves disk and memory content identical, so the reload skip may only fire
     * when the password Merlin was loaded with is still the persisted one: otherwise the node,
     * and every peer answering the reload signal, would keep the retired password loaded.
     */
    @Test
    public void resetKeyStore_reloadsAgainWhenThePersistedPasswordChangedUnderIdenticalContent() {
        runTheTaskAdmittingTheCallersTransactionInline();
        doReturn(List.of()).when(cryptoService).validateKeyStoreCertificateTypes(any());
        when(securityUtil.areKeystoresIdentical(any(), any())).thenReturn(true);
        AtomicReference<String> persistedPassword = new AtomicReference<>("the-first-password");
        when(persistenceInfo.getName()).thenReturn(DOMIBUS_KEYSTORE_NAME);
        when(persistenceInfo.getType()).thenReturn("pkcs12");
        when(persistenceInfo.getPassword()).thenAnswer(invocation -> persistedPassword.get());
        when(keystorePersistenceService.getKeyStorePersistenceInfo()).thenReturn(persistenceInfo);
        when(certificateService.getStore(persistenceInfo)).thenReturn(emptyStore());

        cryptoService.resetKeyStore();
        cryptoService.resetKeyStore();
        verify(signalService, times(1)).signalKeyStoreUpdate(any());

        persistedPassword.set("the-rekeyed-password");
        cryptoService.resetKeyStore();
        verify(signalService, times(2)).signalKeyStoreUpdate(any());
    }

    private KeyStoreContentInfo givenAnUploadIdenticalToTheCurrentStore() {
        KeyStoreContentInfo contentInfo = new KeyStoreContentInfo();
        when(certificateHelper.createStoreContentInfo(any(), any(), any(), any(), anyBoolean()))
                .thenReturn(contentInfo);
        when(certificateService.loadStore(contentInfo)).thenReturn(emptyStore());
        when(securityUtil.areKeystoresIdentical(any(), any())).thenReturn(true);
        return contentInfo;
    }

    private KeyStore emptyStore() {
        try {
            KeyStore keyStore = KeyStore.getInstance("pkcs12");
            keyStore.load(null, null);
            return keyStore;
        } catch (Exception storeFailure) {
            throw new IllegalStateException(storeFailure);
        }
    }

    /**
     * The boundary hands back what the arbitrated operation raised, which is what this provider
     * translates. These helpers stub the shared store boundary rather than the executor underneath
     * it, each on the entry its operations take: the replacements enter the strict entry and the
     * reloads the entry that admits the caller's transaction. Every case above therefore also pins
     * which entry its operation takes, because an operation routed to the other entry never runs
     * its body and leaves the arranged stub unused, which the extension's strict stubs report.
     */
    private void givenTheLockedOperationFailsWith(Throwable failure) {
        when(storeMutationCoordinator.execute(any()))
                .thenThrow(failure);
    }

    private void runTheLockedTaskInline() {
        when(storeMutationCoordinator.execute(any()))
                .thenAnswer(invocation -> invocation.getArgument(0, Supplier.class).get());
    }

    private void runTheTaskAdmittingTheCallersTransactionInline() {
        when(storeMutationCoordinator.executeInCallerTransaction(any()))
                .thenAnswer(invocation -> invocation.getArgument(0, Supplier.class).get());
    }
}
