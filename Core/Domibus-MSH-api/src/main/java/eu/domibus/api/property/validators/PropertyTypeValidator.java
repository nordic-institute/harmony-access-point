package eu.domibus.api.property.validators;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class PropertyTypeValidator implements DomibusPropertyValidator {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PropertyTypeValidator.class);

    String type;

    public PropertyTypeValidator(String type) {
        this.type = type;
    }

    @Override
    public boolean isValid(String propValue) {
        if (StringUtils.isBlank(this.type)) {
            LOG.debug("Regular expression for property type is null; exiting validation.");
            return true;
        }
        if (StringUtils.isBlank(propValue)) {
            LOG.debug("Property value is null; exiting validation.");
            return true;
        }
        return propValue.matches(this.type);
    }
}
