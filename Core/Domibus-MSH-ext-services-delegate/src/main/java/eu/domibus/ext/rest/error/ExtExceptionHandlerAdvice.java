package eu.domibus.ext.rest.error;

import eu.domibus.api.security.AuthenticationException;
import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.ext.exceptions.AuthenticationExtException;
import eu.domibus.ext.exceptions.DomibusServiceExtException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.annotation.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * ControllerAdvice for handling exceptions in EXT REST Api
 *
 * @author Catalin Enache
 * @since 4.2
 */
@ControllerAdvice("eu.domibus.ext.rest")
@RequestMapping(produces = "application/vnd.error+json")
public class ExtExceptionHandlerAdvice extends ResponseEntityExceptionHandler {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ExtExceptionHandlerAdvice.class);

    @Autowired
    ExtExceptionHelper extExceptionHelper;

    @ExceptionHandler(AuthenticationExtException.class)
    public ResponseEntity<ErrorDTO> handleAuthenticationExtException(AuthenticationExtException e) {
        return extExceptionHelper.handleExtException(e);
    }

    @ExceptionHandler(DomibusServiceExtException.class)
    public ResponseEntity<ErrorDTO> handleDomibusServiceExtException(DomibusServiceExtException e) {
        return extExceptionHelper.handleExtException(e);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorDTO> handleException(Exception e) {
        return extExceptionHelper.createResponse(e);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorDTO> handleAccessDeniedException(AccessDeniedException e) {
        return extExceptionHelper.handleExtException(e);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorDTO> handleAuthenticationException(AuthenticationException e) {
        return extExceptionHelper.handleExtException(e);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    protected ResponseEntity<ErrorDTO> handlePathVariableError(final ConstraintViolationException exception) {
        return extExceptionHelper.handleExtException(exception);
    }

    /**
     * Handles the exception behavior for @Valid annotated input methods
     *
     * @param ex      MethodArgumentNotValidException
     * @param headers HttpHeaders
     * @param status  HttpStatus
     * @param request WebRequest
     * @return errors list
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {

        LOG.error(ex.getMessage(), ex);
        BindingResult result = ex.getBindingResult();
        List<String> errorsList = result
                .getAllErrors().stream()
                .map(ObjectError::getDefaultMessage)
                .collect(Collectors.toList());
        return new ResponseEntity(errorsList, ExtExceptionHelper.HTTP_STATUS_INVALID_REQUEST);
    }
}
