package eu.domibus.api.property.validators;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Validates the property contains a comma separated list of valid regular expression
 * - if there are multiple regular expressions each regular expression must start with ^ and end with $, the split is done only when a comma is preceded by a $
 * - if there is only one regular expression it is not mandatory that it starts with ^ and ends with $
 *
 * @author maierga
 * @since 5.2
 */
public class CommaSeparatedRegexListPropertyValidator implements DomibusPropertyValidator {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CommaSeparatedRegexListPropertyValidator.class);

    @Override
    public boolean isValid(String propValue) {
        if (StringUtils.isEmpty(propValue)) {
            return true;
        }
        List<String> regexList = splitAndTrim(propValue);
        if (!isValidList(regexList)) {
            LOG.debug("The property value [{}] is invalid", propValue);
            return false;
        }
        return true;
    }

    private boolean isValidList(List<String> regexList) {
        if (regexList == null) {
            return true;
        }
        RegexPropertyValidator regexPropertyValidator = new RegexPropertyValidator();
        return regexList.stream()
                .allMatch(regex -> {
                    if (!regex.startsWith("^")) {
                        LOG.debug("The property value contains the regular expression [{}] that doesn't start with ^", regex);
                        return false;
                    }
                    if (!regex.endsWith("$")) {
                        LOG.debug("The property value contains the regular expression [{}] that doesn't end with $", regex);
                        return false;
                    }
                    return regexPropertyValidator.isValid(regex);
                });
    }

    /**
     * @param propValue the value to split in tokens
     * @return Split value in tokens at the comma ONLY if a $ precedes it
     */
    public List<String> splitAndTrim(String propValue) {
        if (StringUtils.isBlank(propValue)) {
            return Collections.emptyList();
        }
        propValue = propValue.trim();
        if (propValue.startsWith("^") && propValue.endsWith("$")) {
            return Arrays.stream(propValue.split("(?<=\\$) *,"))
                    .map(String::trim)
                    .toList();
        }
        return List.of(propValue);
    }
}
