package eu.domibus.api.util;

import java.util.regex.Pattern;

/**
 * @author  Cosmin Baciu
 * @since 3.2
 */
public interface RegexUtil {

    boolean matches(String regex, String input);

    Pattern isValid(String propValue);

}
