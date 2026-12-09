package eu.domibus.core.certificate;

import eu.domibus.api.pki.DomibusCertificateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyStorePasswordFileTest {

    @TempDir
    Path securityDirectory;

    private Path keystore() {
        return securityDirectory.resolve("ap-keystore.p12");
    }

    @Test
    void aStorePasswordLivesBesideItsStoreAndAKeyEntryPasswordBesideItsKeystore() {
        assertEquals(securityDirectory.resolve("ap-keystore.p12.password"),
                HarmonyStorePasswordFile.storePasswordFile(keystore()));
        assertEquals(securityDirectory.resolve("ap-keystore.p12.key.password"),
                HarmonyStorePasswordFile.keyEntryPasswordFile(keystore()));
    }

    @Test
    void writeThenReadRoundTripsThePasswordCharactersExactly() {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());
        String generatedShapedPassword = "aB3~`!@#$%^&*()_+={[}]|;:,.<>?/\\'\"-";

        HarmonyStorePasswordFile.write(passwordFile, generatedShapedPassword);

        assertEquals(generatedShapedPassword, HarmonyStorePasswordFile.read(passwordFile));
    }

    @Test
    void writeRestrictsTheFileToItsOwnerAndLeavesNoTemporaryFileBehind() throws IOException {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());

        HarmonyStorePasswordFile.write(passwordFile, "generated-password");

        Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(passwordFile);
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), permissions);
        try (Stream<Path> files = Files.list(securityDirectory)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void writeReplacesAnExistingPasswordKeepingItOwnerOnly() throws IOException {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());
        HarmonyStorePasswordFile.write(passwordFile, "the-generated-password");

        HarmonyStorePasswordFile.write(passwordFile, "the-password-the-console-uploaded");

        assertEquals("the-password-the-console-uploaded", HarmonyStorePasswordFile.read(passwordFile));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(passwordFile));
    }

    /** A file restored by hand carries the line terminator the shell added: it still opens the store. */
    @Test
    void readStripsExactlyTheTrailingLineTerminators() throws IOException {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());
        Files.writeString(passwordFile, "restored-by-hand\r\n", StandardCharsets.UTF_8);

        assertEquals("restored-by-hand", HarmonyStorePasswordFile.read(passwordFile));
    }

    /** A space is a legal password byte everywhere, ends included. */
    @Test
    void readPreservesSurroundingSpaces() throws IOException {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());
        Files.writeString(passwordFile, " padded password \n", StandardCharsets.UTF_8);

        assertEquals(" padded password ", HarmonyStorePasswordFile.read(passwordFile));
    }

    /** A file of nothing but terminators is no password at all: the readers fall through their chains. */
    @Test
    void readAnswersABlankFileAsAbsent() throws IOException {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());
        Files.writeString(passwordFile, "\n\n", StandardCharsets.UTF_8);

        assertNull(HarmonyStorePasswordFile.read(passwordFile));
    }

    /** The write strips what the read strips, so the file never carries invisible characters. */
    @Test
    void writeStripsTheTrailingLineTerminatorsBeforeWriting() throws IOException {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());

        HarmonyStorePasswordFile.write(passwordFile, " console-uploaded\n");

        assertEquals(" console-uploaded", Files.readString(passwordFile, StandardCharsets.UTF_8));
    }

    @Test
    void writeRefusesABlankOrMissingPassword() {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());

        DomibusCertificateException blankRefusal = assertThrows(DomibusCertificateException.class,
                () -> HarmonyStorePasswordFile.write(passwordFile, "\n"));
        assertTrue(blankRefusal.getMessage().contains("Refusing to write a blank password"));
        assertThrows(DomibusCertificateException.class, () -> HarmonyStorePasswordFile.write(passwordFile, null));
        assertFalse(HarmonyStorePasswordFile.exists(passwordFile));
    }

    @Test
    void writeCreatesTheMissingParentDirectory() {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(
                securityDirectory.resolve("stores/ap-keystore.p12"));

        HarmonyStorePasswordFile.write(passwordFile, "generated-password");

        assertEquals("generated-password", HarmonyStorePasswordFile.read(passwordFile));
    }

    @Test
    void existsAnswersForThePasswordFileAlone() {
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(keystore());

        assertFalse(HarmonyStorePasswordFile.exists(passwordFile));
        HarmonyStorePasswordFile.write(passwordFile, "generated-password");
        assertTrue(HarmonyStorePasswordFile.exists(passwordFile));
    }

    /**
     * A password file the service cannot read is a permission fault, and answering it as an absent
     * password would send the operator to the wrong remediation.
     */
    @Test
    void readFailsLoudlyWhenTheFileCannotBeRead() {
        Path unreadable = HarmonyStorePasswordFile.storePasswordFile(
                securityDirectory.resolve("never-written.p12"));

        assertThrows(DomibusCertificateException.class, () -> HarmonyStorePasswordFile.read(unreadable));
    }
}
