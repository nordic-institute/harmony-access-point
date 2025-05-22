package eu.domibus.core.pmode;

import junit.framework.TestCase;

import static eu.domibus.core.pmode.LongestMatchWithWildcard.WILDCARD_CHAR;

/**
 * @author G. Maier
 * @since 5.2
 */
public class LongestMatchWithWildcardTest extends TestCase {

    public void testStartsWithIgnoreCase() {
        String wildcardString = "abcd" + WILDCARD_CHAR;

        assertTrue(LongestMatchWithWildcard.startsWithIgnoreCase("", String.valueOf(WILDCARD_CHAR)));
        assertTrue(LongestMatchWithWildcard.startsWithIgnoreCase("abcd", String.valueOf(WILDCARD_CHAR)));
        assertTrue(LongestMatchWithWildcard.startsWithIgnoreCase("abcd", wildcardString));
        assertTrue(LongestMatchWithWildcard.startsWithIgnoreCase("abcd123", wildcardString));
        assertTrue(LongestMatchWithWildcard.startsWithIgnoreCase("ABCD", wildcardString));
        assertTrue(LongestMatchWithWildcard.startsWithIgnoreCase("ABCD123", wildcardString));

        assertFalse(LongestMatchWithWildcard.startsWithIgnoreCase("", wildcardString));
        assertFalse(LongestMatchWithWildcard.startsWithIgnoreCase("abc", wildcardString));
        assertFalse(LongestMatchWithWildcard.startsWithIgnoreCase("abc123", wildcardString));
        assertFalse(LongestMatchWithWildcard.startsWithIgnoreCase("bcd123", wildcardString));
        assertFalse(LongestMatchWithWildcard.startsWithIgnoreCase("Xbcd123", wildcardString));
    }
}