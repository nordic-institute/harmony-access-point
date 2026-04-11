package eu.domibus.core.pmode;

import eu.domibus.common.model.configuration.Service;
import org.junit.jupiter.api.Test;

import java.util.List;

import static eu.domibus.core.pmode.LongestMatchWithWildcard.WILDCARD_CHAR;
import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author G. Maier
 * @since 5.2
 */
public class LongestMatchWithWildcardTest {
    private final List<Service> pmodeValuesToMatch = List.of(
            buildService("service A", "abcd*"),
            buildService("service B", "abcd-longest*"),
            buildService("service C", "abcd-longest*"),
            buildService("service D", "some*")
    );

    @Test
    void testStartsWithIgnoreCase() {
        String wildcardString = "abcd" + WILDCARD_CHAR;

        assertTrue(LongestMatchWithWildcard.matchesPrefixIgnoreCase("", String.valueOf(WILDCARD_CHAR)));
        assertTrue(LongestMatchWithWildcard.matchesPrefixIgnoreCase("abcd", String.valueOf(WILDCARD_CHAR)));
        assertTrue(LongestMatchWithWildcard.matchesPrefixIgnoreCase("abcd", wildcardString));
        assertTrue(LongestMatchWithWildcard.matchesPrefixIgnoreCase("abcd123", wildcardString));
        assertTrue(LongestMatchWithWildcard.matchesPrefixIgnoreCase("ABCD", wildcardString));
        assertTrue(LongestMatchWithWildcard.matchesPrefixIgnoreCase("ABCD123", wildcardString));

        assertFalse(LongestMatchWithWildcard.matchesPrefixIgnoreCase("", wildcardString));
        assertFalse(LongestMatchWithWildcard.matchesPrefixIgnoreCase("abc", wildcardString));
        assertFalse(LongestMatchWithWildcard.matchesPrefixIgnoreCase("abc123", wildcardString));
        assertFalse(LongestMatchWithWildcard.matchesPrefixIgnoreCase("bcd123", wildcardString));
        assertFalse(LongestMatchWithWildcard.matchesPrefixIgnoreCase("Xbcd123", wildcardString));
    }

    @Test
    void testLongestMatchWhenNoSecondConditionAndNoMatch() {
        final LongestMatchWithWildcard longestMatchWithWildcard = new LongestMatchWithWildcard();
        pmodeValuesToMatch.forEach(service -> longestMatchWithWildcard.storeForLongestMatch("value-with-no-match", service.getValue(), service.getName()));
        assertNull(longestMatchWithWildcard.getStoredValue(), "No match should be found");
    }

    @Test
    void testLongestMatchWhenNoSecondConditionAndOneMatch() {
        final LongestMatchWithWildcard longestMatchWithWildcard = new LongestMatchWithWildcard();
        pmodeValuesToMatch.forEach(service -> longestMatchWithWildcard.storeForLongestMatch("some-value-with-one-match", service.getValue(), service.getName()));
        assertEquals("service D", longestMatchWithWildcard.getStoredValue());
    }

    @Test
    void testLongestMatchWhenNoSecondConditionAndMultipleMatches() {
        final LongestMatchWithWildcard longestMatchWithWildcard = new LongestMatchWithWildcard();
        pmodeValuesToMatch.forEach(service -> longestMatchWithWildcard.storeForLongestMatch("abcd-longest-value-multiple-matches", service.getValue(), service.getName()));
        assertEquals("service B", longestMatchWithWildcard.getStoredValue(), "Should store the name of the first longest match");
    }

    @Test
    void testLongestMatchWhenSecondConditionFalseAndMultipleMatches() {
        final LongestMatchWithWildcard longestMatchWithWildcard = new LongestMatchWithWildcard();
        pmodeValuesToMatch.forEach(service ->
                longestMatchWithWildcard.storeForLongestMatch("abcd-longest-value-multiple-matches", service.getValue(), () -> FALSE, service.getName())
        );
        assertNull(longestMatchWithWildcard.getStoredValue(), "No match should be found when second condition is false");
    }

    @Test
    void testLongestMatchWhenSecondConditionTrueAndMultipleMatches() {
        final LongestMatchWithWildcard longestMatchWithWildcard = new LongestMatchWithWildcard();
        pmodeValuesToMatch.forEach(service ->
                longestMatchWithWildcard.storeForLongestMatch("abcd-longest-value-multiple-matches", service.getValue(), () -> TRUE, service.getName())
        );
        assertEquals("service B", longestMatchWithWildcard.getStoredValue(), "Should store the name of the first longest match when second condition is true");
    }

    private static Service buildService(String name, String value) {
        Service service = new Service();
        service.setName(name);
        service.setValue(value);
        return service;
    }


}