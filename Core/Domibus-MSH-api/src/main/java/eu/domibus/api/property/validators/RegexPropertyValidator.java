package eu.domibus.api.property.validators;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Validates the regular expression property type's pattern, syntax and value.
 *
 * @author Soumya Chandran
 * @since 5.2
 */
public class RegexPropertyValidator implements DomibusPropertyValidator {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(RegexPropertyValidator.class);

    String pattern;

    public RegexPropertyValidator(String pattern) {
        this.pattern = pattern;
    }

    @Override
    public boolean isValid(String propValue) {
        if (StringUtils.isBlank(this.pattern)) {
            LOG.debug("Pattern of the regular expression property type is null; exiting validation.");
            return true;
        }
        if (StringUtils.isBlank(propValue)) {
            LOG.debug("Property value is null; exiting validation.");
            return true;
        }

        try {
            Pattern.compile(propValue);
        } catch (PatternSyntaxException exception) {
            LOG.warn("Invalid regular expression syntax.");
            return false;
        }

        return propValue.matches(this.pattern);
    }
}
