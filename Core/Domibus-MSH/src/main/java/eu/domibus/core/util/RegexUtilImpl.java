package eu.domibus.core.util;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.util.RegexUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * @author  Cosmin Baciu
 * @since 3.2
 */
@Component
public class RegexUtilImpl implements RegexUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(RegexUtilImpl.class);

    protected Map<String, Pattern> patternHashMap = new HashMap<>();

    @Override
    public boolean matches(String regex, String input) {
        Pattern pattern = getPattern(regex);
        Matcher matcher = pattern.matcher(input);
        return matcher.matches();
    }

    protected Pattern getPattern(String regex) {
        if (patternHashMap.containsKey(regex)) {
            return patternHashMap.get(regex);
        }
        Pattern pattern = Pattern.compile(regex);
        patternHashMap.put(regex, pattern);
        return pattern;
    }

    @Override
    public Pattern isValid(String propValue) {
        Pattern patternNoControlChar;
        try {
             patternNoControlChar = Pattern.compile(propValue);
        } catch (PatternSyntaxException exception) {
            throw new PatternSyntaxException("Invalid regular expression syntax." + exception.getDescription(), exception.getPattern(), exception.getIndex());

        }
        return patternNoControlChar;
    }
}
