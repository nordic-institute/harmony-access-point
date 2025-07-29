package eu.domibus.core.rest.validators;

import eu.domibus.api.validators.CustomWhiteListed;

import jakarta.validation.ConstraintValidator;
import java.lang.annotation.Annotation;

/**
 * @author Ion Perpegel
 * @since 4.2
 * <p>
 * Interface for all the blacklist/whitelist validators;
 * All actual validators are located in core package because they are referred from BlackListpropertyChangeListener, created in root application context
 */
public interface BlacklistValidator<A extends Annotation, T> extends ConstraintValidator<A, T> {
    void reset();

    void init();

    void validateWithEmptyWhitelist(T value);

    String getErrorMessage();

    ValidationResult validateWithEmptyWhitelist(T value, CustomWhiteListed customAnnotation);

    ValidationResult validate(T value);

    ValidationResult validateValue(String value);

    ValidationResult validateValue(String value, CustomWhiteListed customAnnotation);

    ValidationResult whiteListValidate(String value, CustomWhiteListed customAnnotation);

    ValidationResult blackListValidate(String value, CustomWhiteListed customAnnotation);
}
