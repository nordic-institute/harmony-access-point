package eu.domibus.core.rest.validators;

import eu.domibus.api.validators.CustomWhiteListed;

import javax.validation.ConstraintValidator;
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

    void validate(T value);

    String getErrorMessage();

    ValidationResult doValidate(T value, CustomWhiteListed customAnnotation);

    ValidationResult doValidate(T value);

    ValidationResult validateValue(String value);

    ValidationResult validateValue(String value, CustomWhiteListed customAnnotation);

    ValidationResult whiteListValidate(String value, CustomWhiteListed customAnnotation);

    ValidationResult blackListValidate(String value, CustomWhiteListed customAnnotation);
}
