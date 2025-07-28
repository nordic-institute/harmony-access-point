package eu.domibus.core.rest.validators;

import eu.domibus.api.validators.CustomWhiteListed;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.validators.ItemsWhiteListed;
import org.apache.commons.collections4.CollectionUtils;
import org.slf4j.Logger;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Custom validator that checks that all Strings in the array do not contain any char from the blacklist
 *
 * @author Ion Perpegel
 * @since 4.1
 */
@Component
public class ItemsBlacklistValidator extends BaseBlacklistValidator<ItemsWhiteListed, String[]> {
    private static final Logger LOG = DomibusLoggerFactory.getLogger(ItemsBlacklistValidator.class);

    @Override
    public String getErrorMessage() {
        return ItemsWhiteListed.MESSAGE;
    }

    @Override
    public ValidationResult validateWithEmptyWhitelist(String[] values, CustomWhiteListed customAnnotation) {
        List<String> list = Arrays.asList(values);
        if (CollectionUtils.isEmpty(list)) {
            LOG.debug("Collection is empty, exiting");
            return ValidationResult.valid();
        }
        List<Character> forbiddenCharacters = list.stream()
                .map(el -> validateValue(el, customAnnotation))
                .filter(ValidationResult::isInvalid)
                .flatMap(validationResult -> validationResult.getForbiddenCharacters().stream())
                .collect(Collectors.toList());

        LOG.debug("Validated values: [{}] and the outcome is valid: [{}]", values, forbiddenCharacters.isEmpty());

        if (forbiddenCharacters.isEmpty()) {
            return ValidationResult.valid();
        }
        return ValidationResult.invalid(forbiddenCharacters);
    }

}
