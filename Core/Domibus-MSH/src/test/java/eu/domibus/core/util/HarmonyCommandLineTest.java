package eu.domibus.core.util;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyCommandLineTest {

    private static final Set<String> VALUE_OPTIONS = Set.of("--db-url", "--db-user");
    private static final Set<String> FLAGS = Set.of("--dry-run");

    private static HarmonyCommandLine parse(String... args) {
        return HarmonyCommandLine.parse(args, VALUE_OPTIONS, FLAGS);
    }

    private static String refusal(String... args) {
        return assertThrows(IllegalArgumentException.class, () -> parse(args)).getMessage();
    }

    @Test
    void declaredOptionsAndFlagsAreRead() {
        HarmonyCommandLine commandLine = parse("--db-url", "jdbc:mysql://db/harmony", "--dry-run", "--db-user", "harmony");

        assertEquals("jdbc:mysql://db/harmony", commandLine.value("--db-url"));
        assertEquals("harmony", commandLine.value("--db-user"));
        assertTrue(commandLine.has("--dry-run"));
    }

    @Test
    void anAbsentOptionAndAnAbsentFlagReadAsAbsent() {
        HarmonyCommandLine commandLine = parse();

        assertEquals(null, commandLine.value("--db-url"));
        assertFalse(commandLine.has("--dry-run"));
    }

    @Test
    void anEmptyArgumentIsAValue() {
        assertEquals("", parse("--db-user", "").value("--db-user"));
    }

    @Test
    void aValueMayHoldHyphensAndEqualSigns() {
        assertEquals("CN=node-1.example.org, O=Example", parse("--db-user", "CN=node-1.example.org, O=Example").value("--db-user"));
    }

    @Test
    void anUndeclaredOptionIsRefusedByName() {
        assertEquals("Unknown option [--db-schema]", refusal("--db-schema", "harmony"));
    }

    @Test
    void anOptionWithoutItsValueIsRefused() {
        assertEquals("Option [--db-user] needs a value", refusal("--db-url", "jdbc:x", "--db-user"));
    }

    @Test
    void anOptionNameIsNeverTakenAsTheValueOfTheOptionBeforeIt() {
        assertEquals("Option [--db-url] needs a value", refusal("--db-url", "--db-user", "harmony"));
    }

    @Test
    void aRepeatedOptionIsRefused() {
        assertEquals("Option [--db-url] is given twice", refusal("--db-url", "jdbc:a", "--db-url", "jdbc:b"));
        assertEquals("Option [--dry-run] is given twice", refusal("--dry-run", "--dry-run"));
    }

    @Test
    void anArgumentThatIsNoOptionIsRefusedByItsPosition() {
        assertEquals("Unexpected argument at position 3", refusal("--db-url", "jdbc:x", "stray"));
    }

    @Test
    void aFlagTakesNoValue() {
        assertEquals("Unexpected argument at position 2", refusal("--dry-run", "true"));
    }

    @Test
    void aPasswordGivenAsAnArgumentIsRefusedAndNeverEchoed() {
        assertEquals("Unknown option [--db-password]", refusal("--db-password", "s3cret"));
        assertEquals("Option [--db-url] needs a value", refusal("--db-url", "--db-password", "s3cret"));
        assertEquals("Unexpected argument at position 1", refusal("s3cret"));
        assertEquals("Unexpected argument at position 1", refusal("--S3cret"));
        assertEquals("Unexpected argument at position 1", refusal("--db-password=s3cret"));
    }
}
