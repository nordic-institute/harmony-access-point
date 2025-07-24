package eu.domibus.core.rest.validators;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.validators.CustomWhiteListed;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import javax.validation.ValidationException;
import java.lang.annotation.Annotation;

public class FieldBlacklistValidatorTest {

    @Tested
    FieldBlacklistValidator fieldBlacklistValidator;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Test
    void shouldValidateWhenBlacklistIsDefined() {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.BLACKLIST_PROPERTY);
            result = "%'\\/";
        }};

        fieldBlacklistValidator.initialize(null);

        String validValue = "abc.";
        String invalidValue = "abc%";
        String emptyValue = "";

        ValidationResult actualValid = fieldBlacklistValidator.doValidate(validValue);
        ValidationResult actualInvalid = fieldBlacklistValidator.doValidate(invalidValue);
        ValidationResult emptyIsValid = fieldBlacklistValidator.doValidate(emptyValue);

        Assertions.assertTrue(actualValid.isValid());
        Assertions.assertFalse(actualInvalid.isValid());
        Assertions.assertTrue(emptyIsValid.isValid());
    }

    @Test
    void shouldValidateWhenBlacklistIsEmpty() {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.BLACKLIST_PROPERTY);
            result = "";
        }};

        fieldBlacklistValidator.initialize(null);

        String invalidValue = "abc%";
        ValidationResult result = fieldBlacklistValidator.doValidate(invalidValue, (CustomWhiteListed) null);

        Assertions.assertTrue(result.isValid());
    }

    @Test
    void shouldThrowWhenInvalid() {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.BLACKLIST_PROPERTY);
            result = "%'\\/";
        }};

        fieldBlacklistValidator.init();

        String validValue = "abc.";
        String invalidValue = "abc%";

        try {
            fieldBlacklistValidator.validate(validValue);
        } catch (IllegalArgumentException ex) {
            Assertions.fail("Should not throw for valid values");
        }
        try {
            fieldBlacklistValidator.validate(invalidValue);
            Assertions.fail("Should throw for invalid values");
        } catch (ValidationException ex) {
        }
    }

    @Test
    void whiteListValidate() {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.WHITELIST_PROPERTY);
            result = "^[\\w\\-\\.: @]*$";
        }};

        CustomWhiteListed customChars = new CustomWhiteListed() {
            @Override
            public String permitted() {
                return "%";
            }

            @Override
            public Class<? extends Annotation> annotationType() {
                return CustomWhiteListed.class;
            }
        };

        fieldBlacklistValidator.initialize(null);

        String validValue = "abc.";
        String invalidValue = "abc%";
        String emptyValue = "";

        ValidationResult actualValid = fieldBlacklistValidator.whiteListValidate(validValue, null);
        ValidationResult actualInvalid = fieldBlacklistValidator.whiteListValidate(invalidValue, customChars);
        ValidationResult emptyIsValid = fieldBlacklistValidator.whiteListValidate(emptyValue, null);

        Assertions.assertTrue(actualValid.isValid());
        Assertions.assertTrue(actualInvalid.isValid());
        Assertions.assertTrue(emptyIsValid.isValid());
    }
}
