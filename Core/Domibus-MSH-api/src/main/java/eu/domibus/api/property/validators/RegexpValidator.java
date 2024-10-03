package eu.domibus.api.property.validators;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class RegexpValidator implements DomibusPropertyValidator {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(RegexpValidator.class);

    String regexp;

    public RegexpValidator(String regexp) {
        this.regexp = regexp;
    }

    @Override
    public boolean isValid(String propValue) {
        if (StringUtils.isBlank(this.regexp)) {
            LOG.debug("Regular expression for property type is null; exiting validation.");
            return true;
        }
        if (StringUtils.isBlank(propValue)) {
            LOG.debug("Property value is null; exiting validation.");
            return true;
        }
        try {
            Pattern.compile(propValue);
        } catch (PatternSyntaxException exception) {
            throw new PatternSyntaxException("Invalid regular expression syntax." + exception.getDescription(), exception.getPattern(), exception.getIndex());

        }

        return propValue.matches(this.regexp);
    }
}
