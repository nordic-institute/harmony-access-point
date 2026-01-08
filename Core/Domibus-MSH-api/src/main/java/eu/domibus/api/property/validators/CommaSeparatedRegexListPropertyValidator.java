package eu.domibus.api.property.validators;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.util.Arrays;

/**
 * Validates the property contains a comma separated list of valid regular expression
 * (each regular expression must start with ^ and end with $, the split is done only when a comma is preceded by a $)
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
        RegexPropertyValidator regexPropertyValidator = new RegexPropertyValidator();
        return Arrays.stream(split(propValue))
                .map(String::trim)
                .allMatch(regex -> {
                    if (!regex.startsWith("^")) {
                        LOG.debug("The property value [{}] contains the regular expression [{}] that doesn't start with ^", propValue, regex);
                        return false;
                    }
                    if (!regex.endsWith("$")) {
                        LOG.debug("The property value [{}] contains the regular expression [{}] that doesn't end with $", propValue, regex);
                        return false;
                    }
                    return regexPropertyValidator.isValid(regex);
                });
    }

    /**
     * @param propValue the value to split in tokens
     * @return Split value in tokens at the comma ONLY if a $ precedes it
     */
    String [] split(String propValue) {
        if (propValue == null) {
            return new String[]{};
        }
        return propValue.split("(?<=\\$),");
    }
}
