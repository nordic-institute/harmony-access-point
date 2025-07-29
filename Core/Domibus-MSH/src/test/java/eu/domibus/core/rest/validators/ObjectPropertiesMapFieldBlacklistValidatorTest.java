package eu.domibus.core.rest.validators;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.validators.CustomWhiteListed;
import eu.domibus.web.rest.ro.JmsFilterRequestRO;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class ObjectPropertiesMapFieldBlacklistValidatorTest {
    @Tested
    ObjectPropertiesMapBlacklistValidator blacklistValidator;

    @Injectable
    ItemsBlacklistValidator listValidator;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Test
    public void handleTestValid_NoClassInfo() {
        String[] arr1 = new String[]{"", "valid value",};
        String[] arr2 = new String[]{"", "valid.value2",};

        Map<String, String[]> queryParams = new HashMap<>();
        queryParams.put("param1", arr1);
        queryParams.put("param2", arr2);

        new Expectations(listValidator) {{
            listValidator.validateWithEmptyWhitelist((String[]) any, (CustomWhiteListed) any);
            result = ValidationResult.valid();
        }};

        ObjectPropertiesMapBlacklistValidator.Parameter payload = new ObjectPropertiesMapBlacklistValidator.Parameter(queryParams, null, null);
        ValidationResult actualValid = blacklistValidator.validateWithEmptyWhitelist(payload, (CustomWhiteListed) null);

        Assertions.assertTrue(actualValid.isValid());
    }

    @Test
    public void handleTestValid_ClassInfo() {
        String[] arr1 = new String[]{"", "valid value",};
        String[] arr2 = new String[]{"", "valid.value",};

        Map<String, String[]> queryParams = new HashMap<>();
        queryParams.put("param1", arr1);
        queryParams.put("param2", arr2);

        new Expectations(listValidator) {{
            listValidator.validateWithEmptyWhitelist((String[]) any, (CustomWhiteListed) any);
            result = ValidationResult.valid();
        }};

        ObjectPropertiesMapBlacklistValidator.Parameter payload =
                new ObjectPropertiesMapBlacklistValidator.Parameter(queryParams, JmsFilterRequestRO.class, null);
        ValidationResult actualValid = blacklistValidator.validateWithEmptyWhitelist(payload, (CustomWhiteListed) null);

        Assertions.assertTrue(actualValid.isValid());
    }

    @Test
    public void handleTestInvalid_ClassInfo() {
        String[] arr1 = new String[]{"", "valid value",};
        String[] arr2 = new String[]{"", "invalid.value;=",};

        Map<String, String[]> queryParams = new HashMap<>();
        queryParams.put("param1", arr1);
        queryParams.put("param2", arr2);

        new Expectations(listValidator) {{
            listValidator.validateWithEmptyWhitelist((String[]) any, (CustomWhiteListed) any);
            result = ValidationResult.invalid(Collections.emptyList());
        }};

        ObjectPropertiesMapBlacklistValidator.Parameter payload =
                new ObjectPropertiesMapBlacklistValidator.Parameter(queryParams, JmsFilterRequestRO.class, null);
        ValidationResult actualValid = blacklistValidator.validateWithEmptyWhitelist(payload, (CustomWhiteListed) null);

        Assertions.assertFalse(actualValid.isValid());
    }
}
