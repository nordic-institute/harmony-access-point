package eu.domibus.core.certificate.provision;

import eu.domibus.core.certificate.HarmonyStorePasswordFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class HarmonyTlsMaterialProvisionerTest {

    private static final String TLS_ALIAS = "node.example.org";

    private static final String TLS_SUBJECT = "CN=node.example.org";

    private static final String FOUND_LINE = "TLS material found on this volume: keystore and truststore present, nothing generated.";

    @Test
    void aDanglingSelectedPasswordFileRefusesBeforeGeneration() throws Exception {
        Path passwordFile = passwordFile(tlsKeystore);
        Path missing = securityDirectory.resolve("missing-password");
        Files.createSymbolicLink(passwordFile, missing);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE, refusal.getReason());
        assertEquals(missing, Files.readSymbolicLink(passwordFile));
        assertFalse(Files.exists(tlsKeystore));
        assertFalse(Files.exists(tlsTruststore));
        assertFalse(Files.exists(passwordFile(tlsTruststore)));
    }

    @Test
    void aStoreInspectionErrorRefusesBeforeAnyCredentialIsGenerated() throws Exception {
        Path loop = securityDirectory.resolve("uninspectable");
        Files.createSymbolicLink(loop, loop.getFileName());
        Path inaccessibleStore = loop.resolve("keystore.p12");
        environment.put("HARMONY_TLS_KEYSTORE_PATH", inaccessibleStore.toString());
        environment.put("HARMONY_TLS_KEYSTORE_PASSWORD", "supplied-password");
        IOException inspection = assertThrows(IOException.class,
                () -> Files.readAttributes(inaccessibleStore, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
        assertFalse(inspection instanceof NoSuchFileException, "the fixture must fail inspection, not report absence");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE, refusal.getReason());
        assertTrue(refusal.getMessage().contains("cannot be inspected"), refusal.getMessage());
        assertEquals(loop.getFileName(), Files.readSymbolicLink(loop));
        assertFalse(Files.exists(tlsKeystore));
        assertFalse(Files.exists(tlsTruststore));
        assertFalse(Files.exists(passwordFile(tlsTruststore)));
        try (Stream<Path> entries = Files.list(securityDirectory)) {
            assertEquals(List.of(loop), entries.toList(), "no material or credential is generated");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"HARMONY_TLS_KEYSTORE_PASSWORD", "HARMONY_TLS_KEYSTORE_PASSWORD_FILE"})
    void aSuppliedPasswordDisplacesADanglingPasswordFile(String variable) throws Exception {
        Path passwordFile = passwordFile(tlsKeystore);
        Path missing = securityDirectory.resolve("missing-password");
        Files.createSymbolicLink(passwordFile, missing);
        Path supplied = securityDirectory.resolve("operator-password");
        Files.writeString(supplied, "supplied-password");
        environment.put(variable, variable.endsWith("_FILE") ? supplied.toString() : "supplied-password");
        environment.put("HARMONY_CLASS_OPERATOR", variable);

        provisioner().provision();

        assertEquals(missing, Files.readSymbolicLink(passwordFile));
        assertNotNull(HarmonySecurityDirectory.openStore(tlsKeystore, "supplied-password"));
    }

    @Test
    void aUsablePasswordFileLinkIsPreservedAndUsed() throws Exception {
        Path passwordFile = passwordFile(tlsKeystore);
        Path target = securityDirectory.resolve("kept-password");
        Files.writeString(target, "kept-password");
        Files.createSymbolicLink(passwordFile, target);

        provisioner().provision();

        assertEquals(target, Files.readSymbolicLink(passwordFile));
        assertEquals("kept-password", Files.readString(target));
        assertNotNull(HarmonySecurityDirectory.openStore(tlsKeystore, "kept-password"));
    }

    /** The provisioner declares its two options: anything else is its own failure line, with no trace and no value. */
    @Test
    void anArgumentTheProvisionerDoesNotDeclareIsItsOwnFailureAndWritesNothing() {
        PrintStream original = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setErr(new PrintStream(captured));
        int status;
        try {
            status = HarmonyTlsMaterialProvisioner.run(
                    new String[]{"--tls-dn", TLS_SUBJECT, "--tls-password", "s3cret"}, environment);
        } finally {
            System.setErr(original);
        }

        assertEquals(HarmonyTlsMaterialProvisioner.EXIT_FAILED, status);
        assertEquals("TLS material provisioning failed: Unknown option [--tls-password]" + System.lineSeparator(),
                captured.toString());
        assertFalse(Files.exists(tlsKeystore));
    }

    /** The invocation the start path makes: both options, the alternative name possibly empty, which is a value. */
    @Test
    void theStartPathInvocationProvisionsWithAnEmptyAlternativeName() {
        int status = HarmonyTlsMaterialProvisioner.run(new String[]{"--tls-dn", TLS_SUBJECT, "--tls-san", ""}, environment);

        assertEquals(HarmonyTlsMaterialProvisioner.EXIT_OK, status);
        assertTrue(Files.exists(tlsKeystore));
    }

    @TempDir
    Path securityDirectory;

    private Map<String, String> environment;

    private Path tlsKeystore;

    private Path tlsTruststore;

    private Path exportedCertificate;

    @BeforeEach
    void setUp() {
        tlsKeystore = securityDirectory.resolve("tls-keystore.p12");
        tlsTruststore = securityDirectory.resolve("tls-truststore.p12");
        exportedCertificate = securityDirectory.resolve("certs/tls-node.cer");
        environment = new HashMap<>(Map.ofEntries(
                Map.entry("HARMONY_TLS_KEYSTORE_PATH", tlsKeystore.toString()),
                Map.entry("HARMONY_TLS_KEYSTORE_TYPE", "pkcs12"),
                Map.entry("HARMONY_TLS_TRUSTSTORE_PATH", tlsTruststore.toString()),
                Map.entry("HARMONY_TLS_TRUSTSTORE_TYPE", "pkcs12"),
                Map.entry("HARMONY_TLS_KEY_ALIAS", TLS_ALIAS),
                Map.entry("HARMONY_TLS_CERT_PATH", exportedCertificate.toString())));
    }

    private HarmonyTlsMaterialProvisioner provisioner() {
        return provisioner(TLS_SUBJECT);
    }

    private HarmonyTlsMaterialProvisioner provisioner(String tlsSubject) {
        return new HarmonyTlsMaterialProvisioner(
                new HarmonyTlsMaterialConfiguration(environment, tlsSubject, "DNS:node.example.org"));
    }

    private String provisionCapturingOutput() {
        PrintStream original = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured));
        try {
            provisioner().provision();
        } finally {
            System.setOut(original);
        }
        return captured.toString();
    }

    private void operatorProvides(String... variables) {
        environment.put("HARMONY_CLASS_OPERATOR", String.join(" ", variables));
    }

    private Path passwordFile(Path store) {
        return HarmonyStorePasswordFile.storePasswordFile(store);
    }

    private String passwordOf(Path store) {
        return HarmonyStorePasswordFile.read(passwordFile(store));
    }

    private X509Certificate certificateIn(Path store, String password) throws Exception {
        return (X509Certificate) HarmonySecurityDirectory.openStore(store, password).getCertificate(TLS_ALIAS);
    }

    // --- Generation and what it leaves -------------------------------------------------------------

    @Test
    void aFirstStartGeneratesBothStoresAndExportsTheCertificate() throws Exception {
        provisioner().provision();

        assertTrue(Files.isRegularFile(tlsKeystore));
        assertTrue(Files.isRegularFile(tlsTruststore));
        // the password of every store it opens sits beside it, and it opens the store
        assertNotNull(HarmonySecurityDirectory.openStore(tlsKeystore, passwordOf(tlsKeystore)).getKey(TLS_ALIAS, passwordOf(tlsKeystore).toCharArray()));
        // the TLS truststore trusts this node's own endpoint, so it can reach itself
        assertNotNull(HarmonySecurityDirectory.openStore(tlsTruststore, passwordOf(tlsTruststore)).getCertificate(TLS_ALIAS));
        assertTrue(Files.isRegularFile(exportedCertificate));
    }

    @Test
    void theExportedCertificateIsTheGeneratedOne() throws Exception {
        provisioner().provision();

        X509Certificate inStore = certificateIn(tlsKeystore, passwordOf(tlsKeystore));
        assertTrue(Arrays.equals(inStore.getEncoded(), Files.readAllBytes(exportedCertificate)));
    }

    @Test
    void aSecondStartRegeneratesNothingAndSaysWhatItFound() throws Exception {
        provisioner().provision();
        Map<String, String> afterFirstStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        String secondStart = provisionCapturingOutput();

        assertEquals(afterFirstStart, HarmonySecurityDirectory.snapshot(securityDirectory));
        // the node that found the volume settled says so, which is what tells a real arbitration
        // from a sequential boot
        assertTrue(secondStart.contains(FOUND_LINE), "the second start reports the TLS material it found");
        assertFalse(secondStart.contains("Creating new"), "the second start generated nothing");
    }

    /** The export is written by the generation alone: a present keystore is never exported from. */
    @Test
    void aPresentKeystoreIsOpenedAndNeverExportedFrom() throws Exception {
        provisioner().provision();
        byte[] placedKeystore = Files.readAllBytes(tlsKeystore);
        String placedPassword = passwordOf(tlsKeystore);
        Files.delete(exportedCertificate);
        Files.delete(passwordFile(tlsKeystore));
        operatorProvides("HARMONY_TLS_KEYSTORE_PATH", "HARMONY_TLS_KEYSTORE_PASSWORD");
        environment.put("HARMONY_TLS_KEYSTORE_PASSWORD", placedPassword);

        String output = provisionCapturingOutput();

        assertTrue(Arrays.equals(placedKeystore, Files.readAllBytes(tlsKeystore)));
        assertFalse(HarmonyStorePasswordFile.exists(passwordFile(tlsKeystore)), "a supplied password is never written down");
        assertFalse(Files.exists(exportedCertificate), "a start that generated nothing exports nothing");
        assertFalse(output.contains("Warning"), "a declared location holding a store is not warned about");
    }

    /** A stale or unreadable export is left as it is: nothing reads it and nothing maintains it. */
    @Test
    void aStaleOrUnreadableExportIsLeftAsItIs() throws Exception {
        provisioner().provision();
        Files.writeString(exportedCertificate, "not a certificate");

        String output = provisionCapturingOutput();

        assertFalse(output.contains("Exported"), output);
        assertEquals("not a certificate", Files.readString(exportedCertificate));
    }

    /** A truststore created beside a keystore already there trusts the certificate that keystore holds. */
    @Test
    void aNewTruststoreBesideAPresentKeystoreTrustsItsCertificate() throws Exception {
        provisioner().provision();
        byte[] keystoreBytes = Files.readAllBytes(tlsKeystore);
        Files.delete(tlsTruststore);
        Files.delete(passwordFile(tlsTruststore));

        String output = provisionCapturingOutput();

        assertTrue(output.contains("Creating new TLS truststore."), output);
        assertFalse(output.contains("Creating new TLS keystore."), output);
        assertTrue(Arrays.equals(keystoreBytes, Files.readAllBytes(tlsKeystore)), "the present keystore is untouched");
        X509Certificate inKeystore = certificateIn(tlsKeystore, passwordOf(tlsKeystore));
        X509Certificate trusted = certificateIn(tlsTruststore, passwordOf(tlsTruststore));
        assertTrue(Arrays.equals(inKeystore.getEncoded(), trusted.getEncoded()));
    }

    // --- What exists is never mutated ------------------------------------------------------------

    /**
     * A migrated truststore can hold a private-key entry under the platform alias. It is never
     * written over and the start succeeds without a word about it.
     */
    @Test
    void aTruststoreKeyEntryUnderTheAliasIsLeftUntouchedAndTheStartSucceeds() throws Exception {
        provisioner().provision();
        String password = passwordOf(tlsTruststore);
        seedStoreWithKeyEntry(tlsTruststore, password, TLS_ALIAS, password);
        byte[] fabricated = Files.readAllBytes(tlsTruststore);

        String output = provisionCapturingOutput();

        assertTrue(Arrays.equals(fabricated, Files.readAllBytes(tlsTruststore)),
                "the truststore is byte-identical after the start");
        assertTrue(output.contains(FOUND_LINE), output);
    }

    /** The endpoint re-keyed: the existing truststore keeps the entry it had, nothing follows the keystore. */
    @Test
    void aRegeneratedKeystoreLeavesTheExistingTruststoreEntryAsItIs() throws Exception {
        provisioner().provision();
        byte[] truststoreBytes = Files.readAllBytes(tlsTruststore);
        Files.delete(tlsKeystore);
        Files.delete(passwordFile(tlsKeystore));

        String output = provisionCapturingOutput();

        assertTrue(output.contains("Creating new TLS keystore."), output);
        assertTrue(Arrays.equals(truststoreBytes, Files.readAllBytes(tlsTruststore)),
                "the truststore is byte-identical after the start");
        X509Certificate inKeystore = certificateIn(tlsKeystore, passwordOf(tlsKeystore));
        X509Certificate trusted = certificateIn(tlsTruststore, passwordOf(tlsTruststore));
        assertFalse(Arrays.equals(inKeystore.getEncoded(), trusted.getEncoded()),
                "the old entry stays, the new certificate is not imported");
    }

    /** An existing truststore whose alias is free stays as it is: no entry is seeded into it. */
    @Test
    void anExistingTruststoreMissingTheOwnCertificateIsLeftAsItIs() throws Exception {
        provisioner().provision();
        String password = passwordOf(tlsTruststore);
        HarmonySecurityDirectory.seedEmptyStore(tlsTruststore, password);
        byte[] emptyTruststore = Files.readAllBytes(tlsTruststore);

        String output = provisionCapturingOutput();

        assertTrue(Arrays.equals(emptyTruststore, Files.readAllBytes(tlsTruststore)),
                "the truststore is byte-identical after the start");
        assertFalse(output.contains("Imported"), output);
    }

    // --- The location -----------------------------------------------------------------------------

    /**
     * A declared location holding no store receives a generated one under the supplied password,
     * with a warning naming the governing variable and no password file written for a supplied password.
     */
    @Test
    void aDeclaredLocationHoldingNoStoreGeneratesUnderTheSuppliedPasswordWithAWarning() throws Exception {
        operatorProvides("HARMONY_TLS_KEYSTORE_PATH", "HARMONY_TLS_KEYSTORE_PASSWORD");
        environment.put("HARMONY_TLS_KEYSTORE_PASSWORD", "the-operators-own");

        String output = provisionCapturingOutput();

        assertTrue(output.contains("Warning: the TLS keystore is being created at [" + tlsKeystore
                + "], a location declared through HARMONY_TLS_KEYSTORE_PATH where no store was found."), output);
        assertFalse(output.contains("a location declared through HARMONY_TLS_TRUSTSTORE_PATH"), output);
        assertNotNull(certificateIn(tlsKeystore, "the-operators-own"));
        assertFalse(HarmonyStorePasswordFile.exists(passwordFile(tlsKeystore)), "a supplied password is never written down");
        assertTrue(HarmonyStorePasswordFile.exists(passwordFile(tlsTruststore)), "the sibling with no supplied password settles its own");
    }

    /** A present store at a declared path is read and validated as any other, whatever its password's alphabet. */
    @Test
    void aPresentJksStoreAtADeclaredPathOpensUnderANonAsciiPasswordAndIsLeftAlone() throws Exception {
        String nonAscii = "Ä1aöπ€üñ-Στλς";
        Path declared = securityDirectory.resolve("operator-tls-truststore.jks");
        KeyStore placedStore = KeyStore.getInstance("JKS");
        placedStore.load(null, null);
        try (var content = Files.newOutputStream(declared)) {
            placedStore.store(content, nonAscii.toCharArray());
        }
        byte[] placed = Files.readAllBytes(declared);
        environment.put("HARMONY_TLS_TRUSTSTORE_PATH", declared.toString());
        environment.put("HARMONY_TLS_TRUSTSTORE_TYPE", "JKS");
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD", nonAscii);
        operatorProvides("HARMONY_TLS_TRUSTSTORE_PATH", "HARMONY_TLS_TRUSTSTORE_PASSWORD");

        String output = provisionCapturingOutput();

        assertTrue(Arrays.equals(placed, Files.readAllBytes(declared)), "the placed store is byte-identical after the start");
        assertFalse(output.contains("Warning"), output);
    }

    /** A directory at the location is an occupied name: nothing is generated over it, and nothing else either. */
    @Test
    void aDirectoryAtTheStoreLocationRefusesBeforeAnyGeneration() throws Exception {
        Files.createDirectories(tlsKeystore);
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE, refusal.getReason());
        assertTrue(refusal.getMessage().contains("occupied by something that is not a store file"), refusal.getMessage());
        assertTrue(Files.isDirectory(tlsKeystore));
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory), "a refusal writes nothing");
        assertFalse(Files.exists(tlsTruststore), "the sibling is not generated either");
    }

    /** A link whose target is gone occupies the name: it is not a free location. */
    @Test
    void aDanglingLinkAtTheStoreLocationRefusesAsAnOccupiedName() throws Exception {
        Files.createSymbolicLink(tlsKeystore, securityDirectory.resolve("gone.p12"));

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE, refusal.getReason());
        assertTrue(Files.isSymbolicLink(tlsKeystore), "the link is left as it was");
        assertFalse(Files.exists(tlsTruststore));
        assertFalse(HarmonyStorePasswordFile.exists(passwordFile(tlsKeystore)), "no credential is generated");
    }

    /** A usable link to a store file is a present store: it opens and nothing is generated. */
    @Test
    void aLinkToAStoreFileIsAPresentStoreThatOpens() throws Exception {
        provisioner().provision();
        Path moved = securityDirectory.resolve("delivered").resolve("keystore.p12");
        Files.createDirectories(moved.getParent());
        Files.move(tlsKeystore, moved);
        Files.createSymbolicLink(tlsKeystore, moved);

        String output = provisionCapturingOutput();

        assertFalse(output.contains("Creating new"), output);
        assertTrue(output.contains(FOUND_LINE), output);
    }

    @Test
    void aMissingCertificatePathVariableFailsNamingIt() {
        environment.remove("HARMONY_TLS_CERT_PATH");

        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> provisioner().provision());

        assertTrue(failure.getMessage().contains("HARMONY_TLS_CERT_PATH"));
    }

    /**
     * The certificate subject is assessed with every other refusal: a run that cannot generate what
     * it is about to be asked for stops before a single sibling artifact is written.
     */
    @Test
    void aBlankTlsSubjectRefusesWithZeroMutation() throws Exception {
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner(" ").provision());

        assertEquals(HarmonyProvisionRefusal.Reason.CERTIFICATE_SUBJECT_MISSING, refusal.getReason());
        assertTrue(refusal.getMessage().contains("TLS certificate"));
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory));
    }

    // --- The password selected for a store --------------------------------------------------------

    /** The rule and the channel are both named, and the refusal writes nothing. */
    @Test
    void aNonAsciiOperatorStorePasswordRefusesNamingTheRuleAndTheChannel() throws Exception {
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD", "Ä1aöπ€üñ-Στλς");
        operatorProvides("HARMONY_TLS_TRUSTSTORE_PASSWORD");
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_NOT_ASCII, refusal.getReason());
        assertTrue(refusal.getMessage().contains("printable ASCII"));
        assertTrue(refusal.getMessage().contains("came from the operator environment"));
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory));
    }

    /** The rule does not look at the store format: material is never created under such a password. */
    @Test
    void aNonAsciiPasswordRefusesGenerationOfAJksStoreToo() throws Exception {
        environment.put("HARMONY_TLS_TRUSTSTORE_TYPE", "JKS");
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD", "Ä1aöπ€üñ-Στλς");
        operatorProvides("HARMONY_TLS_TRUSTSTORE_PASSWORD");
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_NOT_ASCII, refusal.getReason());
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory));
    }

    /** A control character is outside printable ASCII and is refused with the same rule. */
    @Test
    void aControlCharacterInASettledPasswordIsRefused() {
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD", "tab\there");
        operatorProvides("HARMONY_TLS_TRUSTSTORE_PASSWORD");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_NOT_ASCII, refusal.getReason());
    }

    /**
     * A supplied empty password is a password, not an absence: nothing is created under it and no
     * other source is tried.
     */
    @Test
    void aSuppliedEmptyPasswordRefusesCreationAndWritesNothing() throws Exception {
        environment.put("HARMONY_TLS_KEYSTORE_PASSWORD", "");
        operatorProvides("HARMONY_TLS_KEYSTORE_PASSWORD");
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("TLS keystore password validation failed: a nonempty password is"
                + " required to create it."), refusal.getMessage());
        assertTrue(refusal.getMessage().contains("came from the operator environment"), refusal.getMessage());
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory), "a refusal writes nothing, no generated credential included");
    }

    /**
     * A supplied empty password beside a present store is tried as it is, and the password file is
     * never consulted.
     */
    @Test
    void aSuppliedEmptyPasswordBesideAPresentStoreNeverConsultsTheConservedFile() throws Exception {
        provisioner().provision();
        byte[] keystoreBytes = Files.readAllBytes(tlsKeystore);
        environment.put("HARMONY_TLS_KEYSTORE_PASSWORD", "");
        operatorProvides("HARMONY_TLS_KEYSTORE_PASSWORD");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("came from the operator environment"), refusal.getMessage());
        assertFalse(refusal.getMessage().contains("password file"), refusal.getMessage());
        assertTrue(Arrays.equals(keystoreBytes, Files.readAllBytes(tlsKeystore)));
    }

    /** The key entries' password follows the same rule when the keystore is about to be created. */
    @Test
    void aSuppliedEmptyKeyPasswordRefusesCreation() throws Exception {
        environment.put("HARMONY_TLS_KEY_PASSWORD", "");
        operatorProvides("HARMONY_TLS_KEY_PASSWORD");
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("TLS keystore key password validation failed: a nonempty password"),
                refusal.getMessage());
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory));
    }

    /**
     * Material that already exists is not judged by its alphabet. A password that cannot open it
     * refuses as a rejected password, and the alphabet travels as the hint it is.
     */
    @Test
    void anExistingStoreWhosePasswordTurnedNonAsciiRefusesAsRejectedWithTheAlphabetHint() throws Exception {
        provisioner().provision();
        HarmonyStorePasswordFile.write(passwordFile(tlsKeystore), "Ä1aöπ€üñ-Στλς");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("came from the password file"));
        assertTrue(refusal.getMessage().contains("outside printable ASCII"));
    }

    /**
     * A password fed through the raw upstream form is not supplied for the connector's stores: the
     * connector reads the curated variables alone, so a raw spelling would open nothing it serves,
     * and the platform generates the credential and conserves it beside the store.
     */
    @Test
    void aRawSpellingOfATlsStorePasswordIsNotSuppliedAndThePlatformSettlesItsOwn() throws Exception {
        environment.put("DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD", "raw-fed-password");

        provisioner().provision();

        assertTrue(HarmonyStorePasswordFile.exists(passwordFile(tlsKeystore)));
        assertNotNull(certificateIn(tlsKeystore, passwordOf(tlsKeystore)));
        assertThrows(Exception.class, () -> HarmonySecurityDirectory.openStore(tlsKeystore, "raw-fed-password"));
    }

    /** A store file fault refuses as its own class: the password channel is not the remediation. */
    @Test
    void anUnreadableStoreRefusesAsAFileFaultNotAsAPassword() throws Exception {
        provisioner().provision();
        Files.writeString(tlsKeystore, "left truncated by a disk fault");
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE, refusal.getReason());
        assertTrue(refusal.getMessage().contains(tlsKeystore.toString()));
        assertTrue(refusal.getMessage().contains("cannot be read"));
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory), "a refusal writes nothing");
    }

    /** A password file that is empty is an empty password, said as such, never a missing one. */
    @Test
    void aBlankPasswordFileBesideAPresentStoreRefusesSayingItExistsButIsEmpty() throws Exception {
        provisioner().provision();
        Files.writeString(passwordFile(tlsKeystore), "\n");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("exists but is empty"), refusal.getMessage());
        assertFalse(refusal.getMessage().contains("does not exist"), refusal.getMessage());
    }

    /** An empty password file beside an absent store refuses the creation and is never replaced. */
    @Test
    void aBlankPasswordFileBesideAnAbsentStoreRefusesAndIsNeverReplaced() throws Exception {
        Files.writeString(passwordFile(tlsKeystore), "\n");
        Map<String, String> beforeStart = HarmonySecurityDirectory.snapshot(securityDirectory);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("a nonempty password is required to create it"), refusal.getMessage());
        assertTrue(refusal.getMessage().contains("exists but is empty"), refusal.getMessage());
        assertEquals(beforeStart, HarmonySecurityDirectory.snapshot(securityDirectory), "the empty file is left as it is and nothing is generated");
    }

    /**
     * A password file that cannot be read refuses as the file's fault, not as a missing password.
     */
    @Test
    void anUnreadablePasswordFileRefusesAsAFileFault() throws Exception {
        provisioner().provision();
        Path passwordFile = passwordFile(tlsKeystore);
        passwordFile.toFile().setReadable(false);
        assumeTrue(!Files.isReadable(passwordFile), "this user can read the file regardless of its mode");

        try {
            HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

            assertEquals(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE, refusal.getReason());
            assertTrue(refusal.getMessage().contains(passwordFile.toString()), refusal.getMessage());
        } finally {
            passwordFile.toFile().setReadable(true);
        }
    }

    /**
     * The password file is written before the store it opens, so the state a crash in between
     * leaves is completable by a plain re-run, with the file's password.
     */
    @Test
    void aValidPasswordFileWithoutItsStoreIsReusedToCompleteTheGeneration() throws Exception {
        HarmonyStorePasswordFile.write(passwordFile(tlsKeystore), "crash-left-password");

        provisioner().provision();

        assertNotNull(certificateIn(tlsKeystore, "crash-left-password"));
        assertEquals("crash-left-password", passwordOf(tlsKeystore));
    }

    @Test
    void aPasswordDeliveredAsAFileIsSuppliedJustTheSame() throws Exception {
        Path delivered = securityDirectory.resolve("mounted").resolve("tls-keystore");
        Files.createDirectories(delivered.getParent());
        Files.writeString(delivered, "operator-password" + System.lineSeparator());
        operatorProvides("HARMONY_TLS_KEYSTORE_PATH", "HARMONY_TLS_KEYSTORE_PASSWORD_FILE");
        seedStoreWithKeyEntry(tlsKeystore, "operator-password", TLS_ALIAS, "operator-password");
        environment.put("HARMONY_TLS_KEYSTORE_PASSWORD_FILE", delivered.toString());

        provisioner().provision();

        assertFalse(HarmonyStorePasswordFile.exists(passwordFile(tlsKeystore)),
                "a supplied password is never written down, whichever form delivered it");
    }

    @Test
    void aStoreThatDoesNotOpenUnderItsPasswordFileRefusesNamingThatFile() throws Exception {
        provisioner().provision();
        HarmonyStorePasswordFile.write(passwordFile(tlsKeystore), "not-the-password");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("TLS keystore validation failed."));
        assertTrue(refusal.getMessage().contains("password came from the password file"));
    }

    @Test
    void aStoreWithNoPasswordAnywhereRefusesNamingTheEmptyChain() throws Exception {
        provisioner().provision();
        Files.delete(passwordFile(tlsKeystore));

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> provisioner().provision());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("password is available: no operator value is set and the password file"));
    }

    @Test
    void aSuppliedStorePasswordIsUsedAsGivenAndNeverWrittenDown() throws Exception {
        operatorProvides("HARMONY_TLS_KEYSTORE_PASSWORD");
        environment.put("HARMONY_TLS_KEYSTORE_PASSWORD", "the-operators-own");

        provisioner().provision();

        assertNotNull(certificateIn(tlsKeystore, "the-operators-own"));
        assertFalse(HarmonyStorePasswordFile.exists(passwordFile(tlsKeystore)));
    }

    @Test
    void aRawSpellingOfTheTlsPrivatePasswordNoLongerSetsTheKeyCredentialAtGeneration() throws Exception {
        environment.put("DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD", "raw-key-password");

        provisioner().provision();

        String storePassword = passwordOf(tlsKeystore);
        assertNotNull(HarmonySecurityDirectory.openStore(tlsKeystore, storePassword).getKey(TLS_ALIAS, storePassword.toCharArray()));
        assertThrows(Exception.class, () -> HarmonySecurityDirectory.openStore(tlsKeystore, storePassword).getKey(TLS_ALIAS, "raw-key-password".toCharArray()));
    }

    @Test
    void theTlsKeyVariableProtectsTheGeneratedKeyEntry() throws Exception {
        operatorProvides("HARMONY_TLS_KEY_PASSWORD");
        environment.put("HARMONY_TLS_KEY_PASSWORD", "operator-key-password");

        provisioner().provision();

        String storePassword = passwordOf(tlsKeystore);
        assertNotNull(HarmonySecurityDirectory.openStore(tlsKeystore, storePassword).getKey(TLS_ALIAS, "operator-key-password".toCharArray()));
        assertFalse(Files.exists(HarmonyStorePasswordFile.keyEntryPasswordFile(tlsKeystore)));
    }

    /** The key entries open under the supplied channel else the store's own password, never under a file. */
    @Test
    void aHandFileBesideTheTlsKeystoreIsIgnored() throws Exception {
        Files.createDirectories(securityDirectory);
        HarmonyStorePasswordFile.write(HarmonyStorePasswordFile.keyEntryPasswordFile(tlsKeystore), "hand-tls");

        provisioner().provision();

        String tlsStorePassword = passwordOf(tlsKeystore);
        assertNotNull(HarmonySecurityDirectory.openStore(tlsKeystore, tlsStorePassword).getKey(TLS_ALIAS, tlsStorePassword.toCharArray()));
    }

    @Test
    void aSuppliedTlsPasswordBesideAConservedFileIsNoticedOnce() throws Exception {
        provisioner().provision();
        String generated = passwordOf(tlsTruststore);
        operatorProvides("HARMONY_TLS_TRUSTSTORE_PASSWORD");
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD", generated);

        String output = provisionCapturingOutput();

        String notice = "The TLS truststore password came from HARMONY_TLS_TRUSTSTORE_PASSWORD, the file ["
                + passwordFile(tlsTruststore) + "] is left unused.";
        assertTrue(output.contains(notice), output);
        assertEquals(output.indexOf(notice), output.lastIndexOf(notice));
        assertFalse(output.contains(generated), "the value never prints");
    }

    /**
     * A password file displaced by a supplied password is neither read nor compared: a bad one is
     * no refusal.
     */
    @Test
    void aDisplacedConservedFileThatOpensNothingIsNotReadWhenAPasswordIsSupplied() throws Exception {
        provisioner().provision();
        String generated = passwordOf(tlsTruststore);
        Files.writeString(passwordFile(tlsTruststore), "displaced-value-that-opens-nothing");
        operatorProvides("HARMONY_TLS_TRUSTSTORE_PASSWORD");
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD", generated);

        String output = provisionCapturingOutput();

        assertTrue(output.contains("is left unused"), output);
        assertEquals("displaced-value-that-opens-nothing", Files.readString(passwordFile(tlsTruststore)));
    }

    @Test
    void aCompanionNamingTheConservedFileItselfIsNotNoticed() throws Exception {
        provisioner().provision();
        operatorProvides("HARMONY_TLS_TRUSTSTORE_PASSWORD_FILE");
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD_FILE", passwordFile(tlsTruststore).toString());

        String output = provisionCapturingOutput();

        assertFalse(output.contains("is left unused"), output);
    }

    private void seedStoreWithKeyEntry(Path store, String storePassword, String alias, String keyPassword)
            throws Exception {
        KeyStore keyStore = KeyStore.getInstance("pkcs12");
        keyStore.load(null, null);
        KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();
        keyStore.setKeyEntry(alias, keyPair.getPrivate(), keyPassword.toCharArray(),
                new Certificate[]{HarmonyCertificateGenerator.selfSignedCertificate(
                        HarmonyCertificateGenerator.CertificateProfile.TLS_ENDPOINT, keyPair, TLS_SUBJECT, "DNS:node.example.org")});
        try (var content = Files.newOutputStream(store)) {
            keyStore.store(content, storePassword.toCharArray());
        }
    }
}
