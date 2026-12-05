package eu.domibus.core.certificate;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.core.rest.validators.FieldBlacklistValidator;
import eu.domibus.core.util.SecurityUtilImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Paths;
import java.security.KeyStore;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CertificateServiceImplRefusalThreadingTest {

    @InjectMocks
    @Spy
    CertificateServiceImpl certificateService;

    @Mock
    CertificateHelper certificateHelper;

    @Mock
    KeystorePersistenceService keystorePersistenceService;

    /** The constructor calls init() on it, so the instance has to exist for the class to build. */
    @Mock
    FieldBlacklistValidator fieldBlacklistValidator;

    @Mock
    SecurityUtilImpl securityUtil;

    @Mock
    KeyStoreContentInfo storeInfo;

    @Mock
    KeystorePersistenceInfo persistenceInfo;

    @Test
    void aDeliveryRefusalLeavesReplaceStoreTypedAndNeverAsACryptoFailure() throws Exception {
        HarmonyImmutableDeliveryException refusal = arrangeUploadRefusedBy(new HarmonyImmutableDeliveryException(
                Paths.get("/var/lib/harmony-ap/ap-truststore.p12"),
                DeliveryShape.SINGLE_FILE_MOUNT,
                new IOException("Device or resource busy")));

        HarmonyImmutableDeliveryException thrown = assertThrows(HarmonyImmutableDeliveryException.class,
                () -> certificateService.replaceStore(storeInfo, persistenceInfo, false));

        assertSame(refusal, thrown);
    }

    /** The counterpart refusal of the same handler chain, asserted beside it. */
    @Test
    void anUnexpectedPersistenceFailureStillBecomesACryptoFailure() throws Exception {
        arrangeUploadRefusedBy(new IllegalStateException("the disk fell over"));

        assertThrows(CryptoException.class,
                () -> certificateService.replaceStore(storeInfo, persistenceInfo, false));
    }

    private <T extends RuntimeException> T arrangeUploadRefusedBy(T failure) throws Exception {
        KeyStore uploaded = KeyStore.getInstance("PKCS12");
        uploaded.load(null, null);
        when(storeInfo.isReadOnly()).thenReturn(false);
        when(storeInfo.getType()).thenReturn("PKCS12");
        // the upload agrees with the disk store's type and password, which is the branch that
        // persists the bytes as they arrived
        when(storeInfo.getContent()).thenReturn(new byte[]{1, 0, 1});
        lenient().when(storeInfo.getPassword()).thenReturn("upload-password");
        lenient().when(persistenceInfo.getType()).thenReturn("PKCS12");
        lenient().when(persistenceInfo.getPassword()).thenReturn("upload-password");
        lenient().when(persistenceInfo.getName()).thenReturn("domibus.truststore");
        doReturn(uploaded).when(certificateService).loadStore(storeInfo);
        doThrow(failure).when(keystorePersistenceService).saveStore(any(byte[].class), any());
        return failure;
    }
}
