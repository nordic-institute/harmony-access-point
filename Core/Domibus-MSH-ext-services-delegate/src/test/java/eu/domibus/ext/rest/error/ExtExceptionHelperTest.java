package eu.domibus.ext.rest.error;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.core.crypto.spi.CryptoSpiException;
import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.ext.exceptions.CryptoExtException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtExceptionHelperTest {

    private final ExtExceptionHelper helper = new ExtExceptionHelper();

    @Test
    void aNestedDeliveryRefusalAnswersConflict() {
        HarmonyImmutableDeliveryException refusal = new HarmonyImmutableDeliveryException(
                Paths.get("/var/lib/harmony-ap/ap-truststore.p12"),
                DeliveryShape.SINGLE_FILE_MOUNT,
                new IOException("Device or resource busy"));

        ResponseEntity<ErrorDTO> answer = helper.handleExtException(new CryptoExtException(refusal));

        assertEquals(HttpStatus.CONFLICT, answer.getStatusCode());
        assertTrue(answer.getBody().getMessage().contains("single-file mount"));
    }

    @Test
    void aPropertyLockAnswersConflictWithItsOwnMessage() {
        HarmonyPropertyLockedException lock = new HarmonyPropertyLockedException(
                "domibus.security.truststore.password", "OPERATOR", "HARMONY_IDENTITY_TRUSTSTORE_PASSWORD",
                HarmonyPropertyLockedException.Reason.DECLARED, null);

        ResponseEntity<ErrorDTO> answer = helper.handleExtException(new CryptoExtException(lock));

        assertEquals(HttpStatus.CONFLICT, answer.getStatusCode());
        assertEquals(lock.getMessage(), answer.getBody().getMessage());
        assertTrue(answer.getBody().getMessage().contains("HARMONY_IDENTITY_TRUSTSTORE_PASSWORD"));
    }

    /**
     * An arbitration failure is answered as a server error on both routes, whatever refusal sits
     * underneath. See {@link ExtExceptionHelper}.
     */
    @Test
    void anArbitrationFailureAnswersTheServersOwnStatusOnBothRoutesAndRescuesNoRefusal() {
        HarmonyPropertyLockedException refusalUnderneath = new HarmonyPropertyLockedException(
                "domibus.security.truststore.password", "OPERATOR", "HARMONY_IDENTITY_TRUSTSTORE_PASSWORD",
                HarmonyPropertyLockedException.Reason.DECLARED, null);
        DomibusSynchronizationException arbitrationFailure = new DomibusSynchronizationException(
                "keystore-synchronization.lock key lock could not be acquired.", refusalUnderneath);

        ResponseEntity<ErrorDTO> overTheStoreFront =
                helper.handleExtException(new CryptoExtException(arbitrationFailure));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, overTheStoreFront.getStatusCode());
        assertEquals("A server error occurred", overTheStoreFront.getBody().getMessage());

        ResponseEntity<ErrorDTO> overTheCryptoRoute = helper.handleExtException(new CryptoExtException(
                new CryptoException(new CryptoSpiException(arbitrationFailure))));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, overTheCryptoRoute.getStatusCode());
        assertEquals("A server error occurred", overTheCryptoRoute.getBody().getMessage());
        assertFalse(overTheCryptoRoute.getBody().getMessage().contains("HARMONY_IDENTITY_TRUSTSTORE_PASSWORD"),
                "the refusal underneath is not rescued, and none of its fields reach the client");

        // the certificate refusal is the other one this helper answers by searching the chain, and
        // it is not rescued either while an arbitration failure stands above it
        DomibusSynchronizationException overACertificateRefusal = new DomibusSynchronizationException(
                "keystore-synchronization.lock key lock could not be acquired.",
                new DomibusCertificateException("Duplicate Issuer and Serial Number found for certificates"));

        ResponseEntity<ErrorDTO> overACertificate = helper.handleExtException(new CryptoExtException(
                new CryptoException(new CryptoSpiException(overACertificateRefusal))));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, overACertificate.getStatusCode());
        assertEquals("A server error occurred", overACertificate.getBody().getMessage());
    }
}
