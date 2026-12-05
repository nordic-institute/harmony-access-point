package eu.domibus.ext.rest.error;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.pmode.PModeValidationException;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.core.crypto.spi.CryptoSpiException;
import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.ext.exceptions.CryptoExtException;
import eu.domibus.ext.exceptions.DomibusErrorCode;
import eu.domibus.ext.exceptions.DomibusServiceExtException;
import mockit.Expectations;
import mockit.FullVerifications;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @since 4.2
 * @author Catalin Enache
 */
@ExtendWith(JMockitExtension.class)
public class ExtExceptionHelperTest {

    @Tested
    ExtExceptionHelper extExceptionHelper;

    @Test
    public void test_handleExtException() {
                final DomibusCoreException domibusCoreException = new DomibusCoreException("core test exception");
        final DomibusServiceExtException extException = new DomibusServiceExtException(DomibusErrorCode.DOM_003, "ext core exception", domibusCoreException);

        new Expectations(extExceptionHelper) {{
        }};

        //tested method
        extExceptionHelper.handleExtException(extException);

        new FullVerifications(extExceptionHelper) {{
            HttpStatus httpStatusActual;
            extExceptionHelper.createResponseFromCoreException((Throwable) any, httpStatusActual = withCapture());
            Assertions.assertEquals(HttpStatus.BAD_REQUEST, httpStatusActual);
        }};
    }

    @Test
    public void test_createResponse() {

        //tested method
        Throwable throwable = new Throwable();
        ResponseEntity<ErrorDTO> result = extExceptionHelper.createResponse(throwable);
        Assertions.assertNotNull(result.getBody());
        Assertions.assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, result.getStatusCode());

        new FullVerifications(extExceptionHelper) {{
            boolean showErrorDetailsActual;
            extExceptionHelper.createResponse(throwable, HttpStatus.INTERNAL_SERVER_ERROR, anyBoolean);
        }};
    }

    @Test
    public void test_getPModeValidationMessage() {
        ValidationIssue validationIssue = new ValidationIssue("test 123");
        List<ValidationIssue> validationIssueList = Collections.singletonList(validationIssue);
        PModeValidationException e = new PModeValidationException(validationIssueList);

        //tested method
        String errorMessage = extExceptionHelper.getPModeValidationMessage(e);
        Assertions.assertTrue(errorMessage.contains("test 123"));
    }

    @Test
    public void test_createResponseFromPModeValidationException() {
        final String errorMessage = "[DOM_003]:PMode validation failed. Validation issues: Initiator party [blue_gw2] of process [tc1Process] not found in business process parties";
        PModeValidationException e = new PModeValidationException(new ArrayList<>());

        new Expectations(extExceptionHelper) {{
            extExceptionHelper.getPModeValidationMessage(e);
            result =  errorMessage;
        }};

        extExceptionHelper.createResponseFromPModeValidationException(e);

        new FullVerifications() {{
            String errorMessageActual;
            extExceptionHelper.createResponse(errorMessageActual = withCapture(), ExtExceptionHelper.HTTP_STATUS_INVALID_REQUEST);
            Assertions.assertEquals(errorMessage, errorMessageActual);
        }};
    }

    @Test
    public void identifyExtErrorCodeFromCoreErrorCode() {
        Assertions.assertEquals(DomibusErrorCode.DOM_009, extExceptionHelper.identifyExtErrorCodeFromCoreErrorCode(DomibusCoreErrorCode.DOM_009));
        Assertions.assertEquals(DomibusErrorCode.DOM_002, extExceptionHelper.identifyExtErrorCodeFromCoreErrorCode(DomibusCoreErrorCode.DOM_002));
    }

    /**
     * The refusal is recognized under the translations the crypto route adds on its way out, so
     * the provider's own wrapper and the interceptor's cannot turn it into a server error. What
     * is not looked past is an arbitration failure that no layer resolved: that one is the
     * server's and is answered as the server's, refusal underneath or not.
     */
    @Test
    public void test_HandlingLockRefusalNested() {
        HarmonyPropertyLockedException lockRefusal = new HarmonyPropertyLockedException(
                "domibus.security.keystore.password", "OPERATOR", "HARMONY_IDENTITY_KEYSTORE_PASSWORD",
                HarmonyPropertyLockedException.Reason.DECLARED, null);
        CryptoExtException cryptoExtException = new CryptoExtException(
                new CryptoSpiException(lockRefusal));

        ResponseEntity<ErrorDTO> response = extExceptionHelper.handleExtException(cryptoExtException);

        Assertions.assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        Assertions.assertNotNull(response.getBody());
        Assertions.assertEquals(lockRefusal.getMessage(), response.getBody().getMessage());
    }

    @Test
    public void test_HandlingDomibusCertificateException1Level(){
        final String errorMessage = "Duplicate Issuer and Serial Number found for certificates: dupissuersn2_new, dupissuersn2.";
        DomibusCertificateException domibusCertificateException = new DomibusCertificateException(errorMessage);
        CryptoExtException cryptoExtException = new CryptoExtException(domibusCertificateException);

        ResponseEntity<ErrorDTO> errorDTOResponseEntity = extExceptionHelper.handleExtException(cryptoExtException);
        Assertions.assertEquals(HttpStatus.BAD_REQUEST, errorDTOResponseEntity.getStatusCode());
        Assertions.assertNotNull(errorDTOResponseEntity.getBody());
        Assertions.assertEquals("[DOM_005]:" + errorMessage, errorDTOResponseEntity.getBody().getMessage());

        // A refusal that keeps its cause is answered with that cause and the one beneath it.
        ResponseEntity<ErrorDTO> readRefusalResponse = extExceptionHelper.handleExtException(new CryptoExtException(storeReadRefusal()));
        Assertions.assertEquals(HttpStatus.BAD_REQUEST, readRefusalResponse.getStatusCode());
        Assertions.assertNotNull(readRefusalResponse.getBody());
        Assertions.assertEquals("Could not get the contents for file [/security/truststore.p12]:Permission denied",
                readRefusalResponse.getBody().getMessage());
    }

    /**
     * The same boundary for the certificate refusal: it is recognized under the crypto route's
     * translations, and an arbitration failure no layer resolved is not one of them.
     */
    @Test
    public void test_HandlingDomibusCertificateExceptionNested(){
        final String errorMessage = "Duplicate Issuer and Serial Number found for certificates: dupissuersn2_new, dupissuersn2.";
        DomibusCertificateException domibusCertificateException = new DomibusCertificateException(errorMessage);
        CryptoSpiException cryptoSpiException = new CryptoSpiException(domibusCertificateException);
        CryptoExtException cryptoExtException = new CryptoExtException(cryptoSpiException);

        ResponseEntity<ErrorDTO> errorDTOResponseEntity = extExceptionHelper.handleExtException(cryptoExtException);
        Assertions.assertEquals(HttpStatus.BAD_REQUEST, errorDTOResponseEntity.getStatusCode());
        Assertions.assertNotNull(errorDTOResponseEntity.getBody());
        Assertions.assertEquals("[DOM_005]:" + errorMessage, errorDTOResponseEntity.getBody().getMessage());

        // Found under the translations, a refusal that keeps its cause is answered with its own
        // message and that cause.
        ResponseEntity<ErrorDTO> readRefusalResponse = extExceptionHelper.handleExtException(
                new CryptoExtException(new CryptoSpiException(storeReadRefusal())));
        Assertions.assertEquals(HttpStatus.BAD_REQUEST, readRefusalResponse.getStatusCode());
        Assertions.assertNotNull(readRefusalResponse.getBody());
        Assertions.assertEquals("[DOM_005]:Could not read store from [/security/truststore.p12]:Could not get the contents for file [/security/truststore.p12]",
                readRefusalResponse.getBody().getMessage());
    }

    private static DomibusCertificateException storeReadRefusal() {
        return new DomibusCertificateException("Could not read store from [/security/truststore.p12]",
                new DomibusConfigurationManagerSpiException("Could not get the contents for file [/security/truststore.p12]",
                        new IOException("Permission denied")));
    }
}
