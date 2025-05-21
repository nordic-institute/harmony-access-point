package eu.domibus.core.pmode;

import eu.domibus.common.model.configuration.Service;

import java.util.function.Predicate;

/**
 * @author G. Maier
 * @since 5.2
 */
public class LongestMatchWithWildcard {
    private String longestWildcardString = "";
    private Service soredValue;

    /**
     * @param serviceValue      the value for which we are searching a match
     * @param pmodeService      the object to store when <code>serviceValue</code> starts with <code>pmodeService.value</code>
     *                          and when <code>pmodeService.value</code> is longer than the previously matched string
     * @param secondCondition   conditon to evaluate if serviceValue starts with and ignoring case pmode service value
     */
    public void storeForLongestMatch(String serviceValue, Service pmodeService, Predicate<Service> secondCondition) {
        String wildcardString = pmodeService.getValue();
        if (!wildcardString.endsWith("*")) {
            return;
        }
        if (longestWildcardString.length() >= wildcardString.length()) {
            return;
        }

        if (startsWithIgnoreCase(serviceValue, wildcardString)
                && secondCondition.test(pmodeService)) {
            longestWildcardString = wildcardString;
            soredValue = pmodeService;
        }
    }

    /**
     * @param string    not null string to check if it starts with <code>substring</code>
     * @param substring not null string that ends with a wildcard character
     * @return true if <code>string</code> starts with <code>substring</code> minus the wildcard character
     * or if <code>substring</code> is the wildcard character
     */
    protected static boolean startsWithIgnoreCase(String string, String substring) {
        return string.length() >= (substring.length() - 1) &&
                string.regionMatches(true, 0, substring, 0, substring.length() - 1);
    }

    public Service getSoredValue() {
        return soredValue;
    }
}
