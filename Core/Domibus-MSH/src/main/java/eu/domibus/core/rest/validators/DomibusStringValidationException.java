package eu.domibus.core.rest.validators;

import jakarta.validation.ValidationException;

/**
 * @author G. Maier
 * @since 5.2
 */
public class DomibusStringValidationException extends ValidationException {
    private final ValidationResult validationResult;

    public DomibusStringValidationException(String message, ValidationResult validationResult) {
        super(message);
        this.validationResult = validationResult;
    }

    public DomibusStringValidationException(ValidationResult validationResult) {
        this.validationResult = validationResult;
    }

    public DomibusStringValidationException(String message, Throwable cause, ValidationResult validationResult) {
        super(message, cause);
        this.validationResult = validationResult;
    }

    public DomibusStringValidationException(Throwable cause, ValidationResult validationResult) {
        super(cause);
        this.validationResult = validationResult;
    }

    public ValidationResult getValidationResult() {
        return validationResult;
    }
}
