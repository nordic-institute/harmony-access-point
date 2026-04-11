package eu.domibus.core.pmode;

import java.util.function.BooleanSupplier;

/**
 * @author G. Maier
 * @since 5.2
 */
public class LongestMatchWithWildcard {
    public static final char WILDCARD_CHAR = '*';

    private String longestPmodeValue = "";
    private String storedValue;

    /**
     * @param userMessageValue  the value from the UserMessage for which we are searching a match
     * @param pmodeValue        the value from the Pmode configuration containing a wildcard that is being checked
     * @param secondCondition   if <code>userMessageValue</code> starts with (ignoring case) <code>pmodeValue</code> and this is a longer match than the previous one
     *                          and if <code>secondCondition</code> is true then store <code>pmodeValueToStore</code>
     * @param pmodeValueToStore the object to store when conditions are satisfied
     *
     */
    public void storeForLongestMatch(String userMessageValue, String pmodeValue, BooleanSupplier secondCondition, String pmodeValueToStore) {
        if (pmodeValue.indexOf(WILDCARD_CHAR) == -1) {
            return;
        }
        if (longestPmodeValue.length() >= pmodeValue.length()) {
            return;
        }

        if (LongestMatchWithWildcard.matchesPrefixIgnoreCase(userMessageValue, pmodeValue)
                && secondCondition.getAsBoolean()) {
            longestPmodeValue = pmodeValue;
            storedValue = pmodeValueToStore;
        }
    }

    public void storeForLongestMatch(String userMessageValue, String pmodeValue, String pmodeValueToStore) {
        storeForLongestMatch(userMessageValue, pmodeValue, () -> Boolean.TRUE, pmodeValueToStore);
    }

    /**
     * @param string    not null string to check if it starts with <code>substring</code>
     * @param substring not null string that ends with a wildcard character
     * @return true if <code>string</code> starts with <code>substring</code> minus the wildcard character
     * or if <code>substring</code> is the wildcard character
     */
    public static boolean matchesPrefixIgnoreCase(String string, String substring) {
        int literalSubstringLength = substring.length() - 1;       //exclude the last char that is the wildcard
        final boolean isTooLongToBeSubstring = string.length() < literalSubstringLength;
        if (isTooLongToBeSubstring) {
            return false;
        }
        //check if string starts with the literal part of substring ignoring case
        return string.regionMatches(true, 0, substring, 0, literalSubstringLength);
    }

    public String getLongestPmodeValue() {
        return longestPmodeValue;
    }

    public String getStoredValue() {
        return storedValue;
    }
}
