package eu.domibus.core.crypto;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.core.certificate.HarmonyStoreMutationCoordinator;
import eu.domibus.core.certificate.TLSGenericTrustStorePersistenceInfoImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TLSGenericCertificateManagerImplTest {

    @Mock
    CertificateService certificateService;

    @Mock
    KeystorePersistenceService keystorePersistenceService;

    @Mock
    DomainContextProvider domainContextProvider;

    @Mock
    TLSGenericTrustStorePersistenceInfoImpl truststorePersistenceInfo;

    @Mock
    SignalService signalService;

    @Mock
    DomibusLocalCacheService domibusLocalCacheService;

    @Mock
    TLSGenericCertificateManagerHelper certificateManagerHelper;

    @Mock
    HarmonyStoreMutationCoordinator storeMutationCoordinator;

    /** True exactly while the arbitration is held, which is what every collaborator below asserts. */
    private final AtomicBoolean insideTheBoundary = new AtomicBoolean();

    private TLSGenericCertificateManagerImpl manager;

    @BeforeEach
    void arbitrationThatRecordsWhatRunsInsideIt() {
        manager = new TLSGenericCertificateManagerImpl(certificateService, keystorePersistenceService,
                domainContextProvider, truststorePersistenceInfo, signalService, domibusLocalCacheService,
                certificateManagerHelper, storeMutationCoordinator);

        // one fixture for the three cases, each entering through only one of the two operations
        lenient().doAnswer(invocation -> {
            insideTheBoundary.set(true);
            try {
                invocation.getArgument(0, Runnable.class).run();
                return null;
            } finally {
                insideTheBoundary.set(false);
            }
        }).when(storeMutationCoordinator).run(any());

        lenient().doAnswer(invocation -> {
            insideTheBoundary.set(true);
            try {
                return invocation.getArgument(0, Supplier.class).get();
            } finally {
                insideTheBoundary.set(false);
            }
        }).when(storeMutationCoordinator).execute(any());
    }

    @Test
    void replacingTheTruststoreAndResettingItAreOneArbitratedOperation() {
        KeyStoreContentInfo contentInfo = new KeyStoreContentInfo();
        doAnswer(invocation -> {
            assertTrue(insideTheBoundary.get());
            return null;
        }).when(certificateService).createOrReplaceStore(contentInfo, truststorePersistenceInfo);
        doAnswer(invocation -> {
            assertTrue(insideTheBoundary.get());
            return null;
        }).when(certificateManagerHelper).resetCache();

        manager.replaceTrustStore(contentInfo);

        assertFalse(insideTheBoundary.get());

        CryptoException replacementFailure = new CryptoException("the store could not be replaced");
        doThrow(replacementFailure).when(certificateService).createOrReplaceStore(contentInfo, truststorePersistenceInfo);

        assertSame(replacementFailure,
                assertThrows(CryptoException.class, () -> manager.replaceTrustStore(contentInfo)));
    }

    @Test
    void addingACertificateAndResettingTheTruststoreAreOneArbitratedOperation() {
        byte[] certificateData = "the-certificate".getBytes();
        when(certificateService.addCertificate(eq(truststorePersistenceInfo), eq(certificateData), eq("an-alias"), anyBoolean()))
                .thenAnswer(invocation -> {
                    assertTrue(insideTheBoundary.get());
                    return true;
                });
        doAnswer(invocation -> {
            assertTrue(insideTheBoundary.get());
            return null;
        }).when(certificateManagerHelper).resetCache();

        assertTrue(manager.addCertificate(certificateData, "an-alias"));
        assertFalse(insideTheBoundary.get());

        // the failing arrangement uses doThrow, because when(mock.call(...)) would invoke the
        // answer above outside the boundary it asserts
        CryptoException additionFailure = new CryptoException("the certificate could not be added");
        doThrow(additionFailure).when(certificateService)
                .addCertificate(eq(truststorePersistenceInfo), eq(certificateData), eq("an-alias"), anyBoolean());

        assertSame(additionFailure,
                assertThrows(CryptoException.class, () -> manager.addCertificate(certificateData, "an-alias")));
    }

    @Test
    void removingACertificateAndResettingTheTruststoreAreOneArbitratedOperation() {
        when(certificateService.removeCertificate(truststorePersistenceInfo, "an-alias"))
                .thenAnswer(invocation -> {
                    assertTrue(insideTheBoundary.get());
                    return true;
                });
        doAnswer(invocation -> {
            assertTrue(insideTheBoundary.get());
            return null;
        }).when(certificateManagerHelper).resetCache();

        assertTrue(manager.removeCertificate("an-alias"));
        assertFalse(insideTheBoundary.get());

        CryptoException removalFailure = new CryptoException("the certificate could not be removed");
        doThrow(removalFailure).when(certificateService).removeCertificate(truststorePersistenceInfo, "an-alias");

        assertSame(removalFailure,
                assertThrows(CryptoException.class, () -> manager.removeCertificate("an-alias")));
    }
}
