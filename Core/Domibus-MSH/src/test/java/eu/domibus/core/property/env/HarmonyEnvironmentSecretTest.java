package eu.domibus.core.property.env;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyEnvironmentSecretTest {

    @TempDir
    Path tempDir;

    private HarmonyEnvironmentSecret secrets(Map<String, String> environment) {
        return new HarmonyEnvironmentSecret(environment::get);
    }

    private Path secretFile(String content) throws IOException {
        Path file = tempDir.resolve("secret.txt");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void theVariableWinsOverItsFileCompanion() {
        assertEquals("fromEnvironment", secrets(Map.of(
                "HARMONY_DB_PASSWORD", "fromEnvironment",
                "HARMONY_DB_PASSWORD_FILE", "/nonexistent/never-read")).read("HARMONY_DB_PASSWORD"));
    }

    @Test
    void anEmptyVariableIsStillTheVariablesAnswer() {
        assertEquals("", secrets(Map.of(
                "HARMONY_DB_PASSWORD", "",
                "HARMONY_DB_PASSWORD_FILE", "/nonexistent/never-read")).read("HARMONY_DB_PASSWORD"));
    }

    @Test
    void theFileCompanionIsReadWithEveryTrailingLineTerminatorStripped() throws IOException {
        for (String content : new String[]{"s3cret\n", "s3cret\r\n", "s3cret\n\n", "s3cret\n\r", "s3cret"}) {
            assertEquals("s3cret", secrets(Map.of("HARMONY_DB_PASSWORD_FILE",
                    secretFile(content).toString())).read("HARMONY_DB_PASSWORD"), content);
        }
    }

    @Test
    void interiorLineBreaksAreValueContent() throws IOException {
        assertEquals("line1\nline2", secrets(Map.of("HARMONY_DB_PASSWORD_FILE",
                secretFile("line1\nline2\n\n").toString())).read("HARMONY_DB_PASSWORD"));
    }

    @Test
    void aFileOfTerminatorsAloneReadsAsTheEmptyPassword() throws IOException {
        assertEquals("", secrets(Map.of("HARMONY_DB_PASSWORD_FILE",
                secretFile("\n\n").toString())).read("HARMONY_DB_PASSWORD"));
    }

    @Test
    void aPasswordOfHostileCharactersArrivesByteForByte() throws IOException {
        String hostile = "A1a 'single \"double $dollar `tick \\back ${SOME_VARIABLE} end";
        assertEquals(hostile, secrets(Map.of("HARMONY_DB_PASSWORD_FILE",
                secretFile(hostile + "\n").toString())).read("HARMONY_DB_PASSWORD"));
    }

    @Test
    void neitherFormSetAnswersAbsent() {
        assertNull(secrets(Map.of()).read("HARMONY_DB_PASSWORD"));
    }

    @Test
    void aPointerThatCannotBeReadRefusesNamingTheVariableAndThePath() {
        String absent = tempDir.resolve("absent.txt").toString();

        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> secrets(Map.of("HARMONY_DB_PASSWORD_FILE", absent)).read("HARMONY_DB_PASSWORD"));

        assertTrue(refusal.getMessage().contains("HARMONY_DB_PASSWORD_FILE"), refusal.getMessage());
        assertTrue(refusal.getMessage().contains(absent), refusal.getMessage());
    }
}
