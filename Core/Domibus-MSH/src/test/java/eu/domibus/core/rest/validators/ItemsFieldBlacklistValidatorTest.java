package eu.domibus.core.rest.validators;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.web.rest.validators.ItemsWhiteListed;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;


public class ItemsFieldBlacklistValidatorTest {
    @Tested
    ItemsBlacklistValidator blacklistValidator;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Test
    void testDoValidate() {
        new Expectations(blacklistValidator) {{
            domibusPropertyProvider.getProperty(FieldBlacklistValidator.BLACKLIST_PROPERTY);
            result = "%'\\/";
        }};

        blacklistValidator.init();

        String[] validValue = new String[]{"", "valid value", "also invalid value"};
        String[] invalidValue = new String[]{"", "valid value", "invalid value%", "invalid value/"};
        String[] emptyValue = new String[]{};

        ValidationResult actualValid = blacklistValidator.doValidate(validValue);
        ValidationResult actualInvalid = blacklistValidator.doValidate(invalidValue);
        ValidationResult emptyIsValid = blacklistValidator.doValidate(emptyValue);

        Assertions.assertTrue(actualValid.isValid());
        Assertions.assertFalse(actualInvalid.isValid());
        assertThat(actualInvalid.getForbiddenCharacters(), Matchers.containsInAnyOrder('%', '/'));
        Assertions.assertTrue(emptyIsValid.isValid());
    }

    @Test
    void testGetErrorMessage() {
        String actual = blacklistValidator.getErrorMessage();
        Assertions.assertEquals(ItemsWhiteListed.MESSAGE, actual);
    }

}
