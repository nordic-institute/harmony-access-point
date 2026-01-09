package eu.domibus.api.property.validators;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class CommaSeparatedRegexListPropertyValidatorTest {
    private final CommaSeparatedRegexListPropertyValidator validator = new CommaSeparatedRegexListPropertyValidator();

    @Test
    void shouldAcceptNull() {
        assertTrue(validator.isValid(null));
    }

    public static Stream<Arguments> provideSplitAndTrimTestValues() {
        return Stream.of(
                Arguments.of("^.*$", List.of("^.*$")),
                Arguments.of("^aaa.*,.*$", List.of("^aaa.*,.*$")),
                Arguments.of("^[a-z]*$,^[A-Z]*$", Arrays.asList("^[a-z]*$", "^[A-Z]*$")),
                Arguments.of("  ^[a-z]*$  ,  ^[A-Z]*$ ", Arrays.asList("^[a-z]*$", "^[A-Z]*$")),
                Arguments.of("  ^[a-z]*$  ,  ^.*,$ ", Arrays.asList("^[a-z]*$", "^.*,$")),
                Arguments.of(".*", List.of(".*")),
                Arguments.of("$,", List.of("$")),
                Arguments.of("^$,$", List.of("^$", "$")),
                Arguments.of("^[a-z*$", List.of("^[a-z*$")),
                Arguments.of("^[a-z]*$,^[A-Z*$", Arrays.asList("^[a-z]*$", "^[A-Z*$"))
        );
    }

    @ParameterizedTest
    @MethodSource("provideSplitAndTrimTestValues")
    void shouldSplitAndTrimCorrectly(String testedValue, List<String> expectedTokens) {
        List<String> split = validator.splitAndTrim(testedValue);
        assertTrue(expectedTokens.containsAll(split) && split.containsAll(expectedTokens),
                "The actual list of tokens " + split + " is different from the expected list " + expectedTokens);
    }


    @ParameterizedTest
    @ValueSource(strings = {"", "^$", "^.*$", "^aaa.*,.*$", "^[a-z]*$,^[A-Z]*$", "  ^[a-z]*$  ,  ^[A-Z]*$ "})
    void shouldAcceptValidValues(String testedValue) {
        assertTrue(validator.isValid(testedValue));
    }

    @ParameterizedTest
    @ValueSource(strings = {".*", "^.*", ".*$", "$,", "^$,$", "^$,^",   //regex tokens that don't start with ^ or don't end with $
            "^[a-z*$", "^[a-z]*$,^[A-Z*$"})                             //regex tokens that are not valid regular expressions
    void shouldNotAcceptInvalidValues(String testedValue) {
        assertFalse(validator.isValid(testedValue));
    }
}
