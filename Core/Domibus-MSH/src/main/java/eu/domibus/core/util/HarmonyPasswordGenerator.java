package eu.domibus.core.util;

import java.security.SecureRandom;

/**
 * The passwords the platform generates for the material and the accounts it owns, and the single
 * home of the policy they follow.
 *
 * <p>The policy is not a free choice. A generated store password becomes the value of a
 * password-typed property, and the application validates every one of those at start against
 * {@code domibus.properties.passwordPolicy.pattern}: a value that does not match is reported, and
 * an installation that sets {@code domibus.properties.passwordPolicy.enforce} refuses to start on
 * it. So the four floors below (a digit, a lowercase letter, an uppercase letter and one character
 * from the policy's special set, within its length window) are the shipped policy read back as a
 * construction rule, and a test asserts generated passwords against the shipped pattern itself
 * rather than against a copy of it.
 *
 * <p>The special set is the policy's own: every character its special class allows is generated,
 * which is where the alphabet's boundary comes from, and the space is the one printable character
 * that class leaves outside. What the platform supports is wider than what it generates: a password
 * an operator brings is supported whatever its characters, and the only mechanisms that exclude
 * anything are NUL and the line terminators of the password-file medium, both absent by
 * construction. No character is left out for the comfort of a transport: a transport that cannot
 * carry one is a defect of the transport.
 *
 * <p>Bound worth knowing: this satisfies the policy the Access Point ships. An operator who
 * tightens the pattern beyond it gets the application's own report on the generated value.
 */
public final class HarmonyPasswordGenerator {

    private static final String DIGITS = "0123456789";

    private static final String LOWERCASE = "abcdefghijklmnopqrstuvwxyz";

    private static final String UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    /** The policy's special class, complete and in its shipped order. */
    private static final String SPECIAL = "~`!@#$%^&+=_<>.,?:;*/{}()[]|'\"\\-";

    private static final String[] REQUIRED_CLASSES = {DIGITS, LOWERCASE, UPPERCASE, SPECIAL};

    private static final String ALPHABET = DIGITS + LOWERCASE + UPPERCASE + SPECIAL;

    /** Comfortably inside the policy's window, so tightening its maximum does not meet the floor. */
    private static final int LENGTH = 24;

    private static final SecureRandom RANDOM = new SecureRandom();

    private HarmonyPasswordGenerator() {
    }

    public static String generate() {
        char[] password = new char[LENGTH];
        int position = 0;
        for (String required : REQUIRED_CLASSES) {
            password[position++] = anyOf(required);
        }
        while (position < LENGTH) {
            password[position++] = anyOf(ALPHABET);
        }
        shuffle(password);
        return new String(password);
    }

    private static char anyOf(String characters) {
        return characters.charAt(RANDOM.nextInt(characters.length()));
    }

    /** So the characters satisfying each floor hold no fixed position. */
    private static void shuffle(char[] password) {
        for (int index = password.length - 1; index > 0; index--) {
            int swapWith = RANDOM.nextInt(index + 1);
            char held = password[index];
            password[index] = password[swapWith];
            password[swapWith] = held;
        }
    }
}
