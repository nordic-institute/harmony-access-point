package eu.domibus.core.certificate;

import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator;
import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator.CertificateProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class HarmonyStoreFileTest {

    private static final String DESCRIPTION = "TLS keystore";

    @TempDir
    Path securityDirectory;

    private Path storePath() {
        return securityDirectory.resolve("tls-keystore.p12");
    }

    @Test
    void saveOpenAndKeyEntryRoundTrip() {
        Path path = storePath();
        assertFalse(HarmonyStoreFile.exists(path));

        KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();
        X509Certificate certificate = HarmonyCertificateGenerator.selfSignedCertificate(
                CertificateProfile.TLS_ENDPOINT, keyPair, "CN=unit.example.org", "DNS:unit.example.org");
        KeyStore created = HarmonyStoreFile.emptyStore("pkcs12", DESCRIPTION);
        HarmonyStoreFile.putKeyEntry(created, "unit-alias", keyPair, certificate, "key-entry-password");
        HarmonyStoreFile.saveNew(path, DESCRIPTION, created, "store-password");

        assertTrue(HarmonyStoreFile.exists(path));
        assertTrue(HarmonyStoreFile.opens(path, "pkcs12", DESCRIPTION, "store-password"));
        KeyStore reopened = HarmonyStoreFile.open(path, "pkcs12", DESCRIPTION, "store-password");
        assertNotNull(HarmonyStoreFile.certificateOf(reopened, "unit-alias"));
        assertTrue(HarmonyStoreFile.keyEntryOpens(reopened, "unit-alias", "key-entry-password"));
        assertFalse(HarmonyStoreFile.keyEntryOpens(reopened, "unit-alias", "not-the-key-password"));
    }

    /** The occupancy question the TLS resource authority asks before it opens a key entry. */
    @Test
    void aliasOccupancyIsAnsweredPerEntry() {
        KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();
        X509Certificate certificate = HarmonyCertificateGenerator.selfSignedCertificate(
                CertificateProfile.TLS_ENDPOINT, keyPair, "CN=unit.example.org", "DNS:unit.example.org");
        KeyStore created = HarmonyStoreFile.emptyStore("pkcs12", DESCRIPTION);
        HarmonyStoreFile.putKeyEntry(created, "key-alias", keyPair, certificate, "key-entry-password");
        HarmonyStoreFile.putTrustedCertificate(created, "trusted-alias", certificate);

        assertTrue(HarmonyStoreFile.containsAlias(created, "key-alias"));
        assertTrue(HarmonyStoreFile.containsAlias(created, "trusted-alias"));
        assertFalse(HarmonyStoreFile.containsAlias(created, "absent-alias"));
    }

    /**
     * The creation writer refuses a name that is taken and leaves the file as it was.
     */
    @Test
    void saveNewRefusesATakenName() throws Exception {
        Path path = securityDirectory.resolve("ap-keystore.p12");
        KeyStore first = HarmonyStoreFile.emptyStore("pkcs12", "AP identity keystore");
        HarmonyStoreFile.saveNew(path, "AP identity keystore", first, "first-password");
        byte[] firstBytes = Files.readAllBytes(path);
        assertTrue(HarmonyStoreFile.exists(path));
        assertTrue(HarmonyStoreFile.opens(path, "pkcs12", "AP identity keystore", "first-password"));

        KeyStore second = HarmonyStoreFile.emptyStore("pkcs12", "AP identity keystore");
        assertThrows(DomibusCertificateException.class,
                () -> HarmonyStoreFile.saveNew(path, "AP identity keystore", second, "second-password"));
        assertArrayEquals(firstBytes, Files.readAllBytes(path));

    }

    @Test
    void opensAnswersFalseForAWrongStorePassword() {
        Path path = storePath();
        HarmonyStoreFile.saveNew(path, DESCRIPTION, HarmonyStoreFile.emptyStore("pkcs12", DESCRIPTION), "store-password");

        assertFalse(HarmonyStoreFile.opens(path, "pkcs12", DESCRIPTION, "not-the-store-password"));
    }

    /** A file fault must not answer as a rejected password: the operator would fix the wrong thing. */
    @Test
    void opensFailsLoudlyWhenTheFileIsNotAStore() throws IOException {
        Path path = storePath();
        Files.writeString(path, "not a keystore at all");

        assertThrows(DomibusCertificateException.class,
                () -> HarmonyStoreFile.opens(path, "pkcs12", DESCRIPTION, "any-password"));
    }

    @Test
    void opensFailsLoudlyWhenTheFileCannotBeRead() {
        Path path = storePath();
        HarmonyStoreFile.saveNew(path, DESCRIPTION, HarmonyStoreFile.emptyStore("pkcs12", DESCRIPTION), "store-password");
        path.toFile().setReadable(false);
        assumeTrue(!Files.isReadable(path), "this user can read the file regardless of its mode");

        try {
            assertThrows(DomibusCertificateException.class,
                    () -> HarmonyStoreFile.opens(path, "pkcs12", DESCRIPTION, "store-password"));
        } finally {
            path.toFile().setReadable(true);
        }
    }
}
