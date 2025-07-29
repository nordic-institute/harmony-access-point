package eu.domibus.core.rest.validators;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collector;

/**
 * @author G. Maier
 * @since 5.2
 */
public class ValidationResult {
    private static final ValidationResult VALID_RESULT = new ValidationResult(true, Collections.emptySet());

    private final boolean valid;
    private final Set<Character> forbiddenCharacters;

    public static ValidationResult invalid(List<Character> forbiddenCharacters) {
        return new ValidationResult(false, Set.copyOf(forbiddenCharacters));
    }

    public static ValidationResult valid() {
        return VALID_RESULT;
    }

    private ValidationResult(boolean valid, Set<Character> forbiddenCharacters) {
        this.valid = valid;
        this.forbiddenCharacters = forbiddenCharacters;
    }

    public static Collector<? super ValidationResult, Object, ValidationResult> joining() {
        return null;
    }

    public boolean isValid() {
        return valid;
    }

    public boolean isInvalid() {
        return !isValid();
    }

    public Set<Character> getForbiddenCharacters() {
        return forbiddenCharacters;
    }
}
