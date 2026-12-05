package eu.domibus.core.rest.validators;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.validators.CustomWhiteListed;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import jakarta.validation.ValidationException;
import java.lang.annotation.Annotation;
import java.util.stream.Stream;

public class FieldBlacklistValidatorTest {

    @Tested
    FieldBlacklistValidator fieldBlacklistValidator;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @ParameterizedTest
    @CsvSource(value = {"abc.,true", "abc%,false", "EMPTY,true"}, emptyValue = "EMPTY")
    void shouldValidateWithEmptyWhitelistWhenBlacklistIsDefined(String testedValue, boolean expectedIsValid) {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.BLACKLIST_PROPERTY);
            result = "%'\\/";
        }};

        fieldBlacklistValidator.initialize(null);

        ValidationResult actualValid = fieldBlacklistValidator.validate(testedValue);

        Assertions.assertEquals(expectedIsValid, actualValid.isValid());
    }

    @Test
    void shouldValidateWithEmptyWhitelistWhenBlacklistIsEmpty() {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.BLACKLIST_PROPERTY);
            result = "";
        }};

        fieldBlacklistValidator.initialize(null);

        String invalidValue = "abc%";
        ValidationResult result = fieldBlacklistValidator.validateWithEmptyWhitelist(invalidValue, (CustomWhiteListed) null);

        Assertions.assertTrue(result.isValid());
    }

    @ParameterizedTest
    @CsvSource(value = {"abc.,false", "abc%,true"})
    void shouldThrowWhenInvalid(String testedValue, boolean expectedToThrow) {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.BLACKLIST_PROPERTY);
            result = "%'\\/";
        }};

        fieldBlacklistValidator.init();

        try {
            fieldBlacklistValidator.validateWithEmptyWhitelist(testedValue);
            if (expectedToThrow) {
                Assertions.fail("Should throw exception for invalid value [" + testedValue + "]");
            }
        } catch (Exception ex) {
            if (!expectedToThrow) {
                Assertions.fail("Should not throw for valid value [" + testedValue + "]", ex);
            }
        }
    }

    private static Stream<Arguments> provideWhiteListValidateWithEmptyWhitelistArguments() {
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

        return Stream.of(
                Arguments.of("abc.", null, true),
                Arguments.of("abc%", customChars, true),
                Arguments.of("", null, true)
            );
    }

    @ParameterizedTest
    @MethodSource("provideWhiteListValidateWithEmptyWhitelistArguments")
    void whiteListValidateWithEmptyWhitelist(String testedValue, CustomWhiteListed whiteListed, boolean expectedIsValid) {
        new Expectations(fieldBlacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.WHITELIST_PROPERTY);
            result = "^[\\w\\-\\.: @]*$";
        }};

        fieldBlacklistValidator.initialize(null);

        ValidationResult actualValid = fieldBlacklistValidator.whiteListValidate(testedValue, whiteListed);

        Assertions.assertEquals(expectedIsValid, actualValid.isValid());
    }
}
