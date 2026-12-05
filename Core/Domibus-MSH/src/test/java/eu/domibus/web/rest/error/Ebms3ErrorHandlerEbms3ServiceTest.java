package eu.domibus.web.rest.error;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.multitenancy.DomainTaskException;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.web.rest.ro.ErrorRO;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import jakarta.validation.Path;
import java.io.IOException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Ion Perpegel
 * @since 4.1
 */
@SuppressWarnings("ResultOfMethodCallIgnored")
@ExtendWith(JMockitExtension.class)
public class Ebms3ErrorHandlerEbms3ServiceTest {

    @Tested
    ErrorHandlerService errorHandlerService;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Test
    public void testCreateResponseWithStatus() {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        String errorMessage = "Mock error occurred";
        Exception ex = new Exception(errorMessage);
        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty("domibus.exceptions.rest.enable");
            result = true;
        }};

        ResponseEntity<ErrorRO> result = errorHandlerService.createResponse(ex, status);

        assertEquals(status, result.getStatusCode());
        assertEquals("close", Objects.requireNonNull(result.getHeaders().get(HttpHeaders.CONNECTION)).get(0));
        assertEquals(errorMessage, Objects.requireNonNull(result.getBody()).getMessage());
    }

    @Test
    public void testCreateResponse() {
        String errorMessage = "Mock error occurred";
        Exception ex = new Exception(errorMessage);
        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty("domibus.exceptions.rest.enable");
            result = true;
        }};

        ResponseEntity<ErrorRO> result = errorHandlerService.createResponse(ex);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, result.getStatusCode());
        assertEquals("close", Objects.requireNonNull(result.getHeaders().get(HttpHeaders.CONNECTION)).get(0));
        assertEquals(errorMessage, Objects.requireNonNull(result.getBody()).getMessage());
    }

    @Test
    public void getLast(@Injectable Path propertyPath, @Injectable Path.Node pn1, @Injectable Path.Node pn2) {
        Iterator<Path.Node> it = Arrays.asList(pn1,pn2).iterator();
        new Expectations() {{
            propertyPath.iterator();
            result = it;
            pn2.toString();
            result = "pn2_value";
        }};
        String res = errorHandlerService.getLast(propertyPath);
        assertEquals("pn2_value", res);
    }

    /**
     * What the console answers when a store cannot be read and the refusal keeps the read failure
     * as its cause. Raised directly, the refusal's own message is shown. Wrapped by the crypto
     * layer or by a domain task, the error is unwrapped to its root, which is that read failure.
     * With details disabled every route answers the generic message. The status and the closed
     * connection are the same on every route.
     */
    @Test
    public void aStoreReadRefusalIsRenderedPerRouteAndHiddenWhenDetailsAreDisabled(@Injectable DomibusPropertyProvider detailsEnabled,
                                                                                   @Injectable DomibusPropertyProvider detailsDisabled) {
        DomibusCertificateException readRefusal = new DomibusCertificateException("Could not read store from [/security/truststore.p12]",
                new DomibusConfigurationManagerSpiException("Could not get the contents for file [/security/truststore.p12]",
                        new IOException("Permission denied")));
        CryptoException cryptoWrapped = new CryptoException("Could not replace store domibus.truststore", readRefusal);
        DomainTaskException domainWrapped = new DomainTaskException("Could not execute the domain task", readRefusal);
        new Expectations() {{
            detailsEnabled.getBooleanProperty("domibus.exceptions.rest.enable");
            result = true;
            detailsDisabled.getBooleanProperty("domibus.exceptions.rest.enable");
            result = false;
        }};
        GlobalExceptionHandlerAdvice showingDetails = new GlobalExceptionHandlerAdvice(new ErrorHandlerService(detailsEnabled));
        GlobalExceptionHandlerAdvice hidingDetails = new GlobalExceptionHandlerAdvice(new ErrorHandlerService(detailsDisabled));

        assertServerError("[DOM_005]:Could not read store from [/security/truststore.p12]", showingDetails.handleRuntimeException(readRefusal));
        assertServerError("Permission denied", showingDetails.handleRuntimeException(cryptoWrapped));
        assertServerError("Permission denied", showingDetails.handleDomainException(domainWrapped));
        assertServerError(ErrorMessages.DEFAULT_MESSAGE_FOR_GENERIC_ERRORS, hidingDetails.handleRuntimeException(readRefusal));
        assertServerError(ErrorMessages.DEFAULT_MESSAGE_FOR_GENERIC_ERRORS, hidingDetails.handleRuntimeException(cryptoWrapped));
        assertServerError(ErrorMessages.DEFAULT_MESSAGE_FOR_GENERIC_ERRORS, hidingDetails.handleDomainException(domainWrapped));
    }

    private static void assertServerError(String expectedMessage, ResponseEntity<ErrorRO> response) {
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("close", Objects.requireNonNull(response.getHeaders().get(HttpHeaders.CONNECTION)).get(0));
        assertEquals(expectedMessage, Objects.requireNonNull(response.getBody()).getMessage());
    }
}
