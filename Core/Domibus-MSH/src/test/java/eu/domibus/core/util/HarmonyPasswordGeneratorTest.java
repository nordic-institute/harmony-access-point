package eu.domibus.core.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTIES_PASSWORD_POLICY_PATTERN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyPasswordGeneratorTest {

    private static final String SHIPPED_DEFAULTS = "config/domibus-default.properties";

    /** Enough generations that a class floor left to chance shows up rather than hiding. */
    private static final int SAMPLE = 2000;

    private Pattern shippedPasswordPolicy() throws IOException {
        Properties defaults = new Properties();
        try (InputStream shipped = getClass().getClassLoader().getResourceAsStream(SHIPPED_DEFAULTS)) {
            assertNotNull(shipped, SHIPPED_DEFAULTS + " is not on the classpath");
            defaults.load(shipped);
        }
        String pattern = defaults.getProperty(DOMIBUS_PROPERTIES_PASSWORD_POLICY_PATTERN);
        assertNotNull(pattern, DOMIBUS_PROPERTIES_PASSWORD_POLICY_PATTERN + " has no shipped value");
        return Pattern.compile(pattern);
    }

    @Test
    void everyGeneratedPasswordSatisfiesTheShippedPasswordPolicy() throws IOException {
        Pattern policy = shippedPasswordPolicy();

        for (int generation = 0; generation < SAMPLE; generation++) {
            String password = HarmonyPasswordGenerator.generate();
            assertTrue(policy.matcher(password).matches(),
                    "generated password does not satisfy the shipped password policy: " + password);
        }
    }

    /**
     * What the policy costs, so the assertion above is known to be discriminating: length and
     * randomness are not enough, the class floors are the reason this generator exists rather than a
     * call to a random-bytes encoder.
     */
    @Test
    void theShippedPolicyRejectsAPasswordThatOnlyHasLengthAndRandomness() throws IOException {
        Pattern policy = shippedPasswordPolicy();

        assertFalse(policy.matcher("Fs3kQpZ7mTvR2xLdNbHjCyWg4uAe").matches(),
                "a password with no character from the policy's special set should not satisfy it");
    }

    /** The mechanism exclusions are NUL and line terminators, absent by construction with all whitespace. */
    @Test
    void noGeneratedPasswordCarriesWhitespaceOrControlCharacters() {
        for (int generation = 0; generation < SAMPLE; generation++) {
            String password = HarmonyPasswordGenerator.generate();
            assertTrue(password.chars().noneMatch(Character::isWhitespace),
                    "generated password carries whitespace: " + password);
            assertTrue(password.chars().noneMatch(Character::isISOControl),
                    "generated password carries a control character: " + password);
        }
    }

    @Test
    void generatedPasswordsAreDistinctAndCoverTheWholeAlphabet() {
        Set<String> generated = new HashSet<>();
        Set<Character> characters = new HashSet<>();

        for (int generation = 0; generation < SAMPLE; generation++) {
            String password = HarmonyPasswordGenerator.generate();
            generated.add(password);
            password.chars().forEach(character -> characters.add((char) character));
        }

        assertEquals(SAMPLE, generated.size(), "generated passwords repeat");
        // 62 letters and digits plus the thirty-two special characters of the policy's whole set
        assertEquals(94, characters.size(), "the generated alphabet is not the declared one");
    }

    /** The floors hold no fixed position, or the first characters of every password would be guessable. */
    @Test
    void theCharacterSatisfyingEachFloorHoldsNoFixedPosition() {
        Set<Integer> digitPositions = new HashSet<>();

        for (int generation = 0; generation < SAMPLE; generation++) {
            String password = HarmonyPasswordGenerator.generate();
            for (int position = 0; position < password.length(); position++) {
                if (Character.isDigit(password.charAt(position))) {
                    digitPositions.add(position);
                }
            }
        }

        assertEquals(24, digitPositions.size(), "a digit never appears at some position");
    }
}
