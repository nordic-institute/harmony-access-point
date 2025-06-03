package eu.domibus.web.rest.error;

import eu.domibus.api.csv.CsvException;
import eu.domibus.api.exceptions.RequestValidationException;
import eu.domibus.api.multitenancy.DomainTaskException;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.pmode.PModeValidationException;
import eu.domibus.core.message.testservice.TestServiceException;
import eu.domibus.web.rest.ro.ErrorRO;
import eu.domibus.web.rest.ro.TestErrorsInfoRO;
import eu.domibus.web.rest.ro.ValidationResponseRO;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.commons.text.StringEscapeUtils;
import org.hibernate.HibernateException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import jakarta.persistence.RollbackException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @author Ion Perpegel
 * @since 4.0
 * <p>
 * A global error handler for REST interfaces;
 * the last resort if the error is not caught in the controller where it originated
 */

@ControllerAdvice("eu.domibus.web.rest")
@RequestMapping(produces = "application/vnd.error+json")
public class GlobalExceptionHandlerAdvice extends ResponseEntityExceptionHandler {

    private final ErrorHandlerService errorHandlerService;

    public GlobalExceptionHandlerAdvice(ErrorHandlerService errorHandlerService) {
        this.errorHandlerService = errorHandlerService;
    }

    @ExceptionHandler({AccessDeniedException.class})
    public ResponseEntity<ErrorRO> handleAccessDeniedException(AccessDeniedException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler({DomainTaskException.class})
    public ResponseEntity<ErrorRO> handleDomainException(DomainTaskException ex) {
        return handleWrappedException(ex);
    }

    @ExceptionHandler({RollbackException.class})
    public ResponseEntity<ErrorRO> handleRollbackException(RollbackException ex) {
        return handleWrappedException(ex);
    }

    @ExceptionHandler({IllegalArgumentException.class})
    public ResponseEntity<ErrorRO> handleIllegalArgumentException(IllegalArgumentException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({RequestValidationException.class})
    public ResponseEntity<ErrorRO> handleRequestValidationException(RequestValidationException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({ValidationException.class})
    public ResponseEntity<ErrorRO> handleValidationException(ValidationException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({NumberFormatException.class})
    public ResponseEntity<ErrorRO> handleNumberFormatException(NumberFormatException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({TestServiceException.class})
    public ResponseEntity<TestErrorsInfoRO> handleTestServiceException(TestServiceException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.EXPECTATION_FAILED);
    }

    @ExceptionHandler({RuntimeException.class})
    public ResponseEntity<ErrorRO> handleRuntimeException(RuntimeException ex) {
        return errorHandlerService.createResponse(ex);
    }

    @ExceptionHandler({Exception.class})
    public ResponseEntity<ErrorRO> handleException(Exception ex) {
        return errorHandlerService.createResponse(ex);
    }

    @ExceptionHandler({PModeException.class})
    public ResponseEntity<ErrorRO> handlePModeException(PModeException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({PModeValidationException.class})
    public ResponseEntity<ValidationResponseRO> handleValidationException(PModeValidationException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({CsvException.class})
    public ResponseEntity<ErrorRO> handleCsvException(CsvException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler({ConstraintViolationException.class})
    public ResponseEntity<ErrorRO> handleConstraintViolationException(ConstraintViolationException ex) {
        return errorHandlerService.createConstraintViolationResponse(ex);
    }

    @ExceptionHandler({HibernateException.class})
    public ResponseEntity<ErrorRO> handleHibernateException(HibernateException ex) {
        return errorHandlerService.createHibernateExceptionResponse(ex);
    }

    private ResponseEntity<ErrorRO> handleWrappedException(Exception ex) {
        Throwable rootCause = ExceptionUtils.getRootCause(ex) == null ? ex : ExceptionUtils.getRootCause(ex);

        return errorHandlerService.createResponse(rootCause);
    }

    @Override
    public ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatus status, WebRequest request) {
        List<String> list = ex.getBindingResult()
                .getAllErrors().stream()
                .map(ObjectError::getDefaultMessage)
                .map(StringEscapeUtils::escapeHtml4)
                .collect(Collectors.toList());
        return new ResponseEntity(list, HttpStatus.BAD_REQUEST);
    }
}
