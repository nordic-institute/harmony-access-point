package eu.domibus.core.property.tools;

import eu.domibus.HarmonyDeployedSchema;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile.KeyMaterial;
import eu.domibus.core.util.EncryptionUtilImpl;
import org.apache.commons.codec.binary.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class HarmonyEncryptionKeyRotationTest {

    private static final String URL = HarmonyDeployedSchema.url("harmonyKeyRotationToolTest");

    @TempDir
    Path tempDir;

    private final EncryptionUtilImpl crypto = new EncryptionUtilImpl();
    private Connection connection;
    private Path sideFile;
    private KeyMaterial liveKey;
    private KeyMaterial newKey;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(URL);
        HarmonyDeployedSchema.applyTo(connection);
        liveKey = HarmonyEncryptionKeyFile.settleRotationKey(tempDir.resolve("encrypted.key"));
        sideFile = tempDir.resolve("encrypted.key.new");
        newKey = HarmonyEncryptionKeyFile.settleRotationKey(sideFile);
    }

    @AfterEach
    void tearDown() throws Exception {
        HarmonyDeployedSchema.dropFrom(connection);
        connection.close();
    }

    @Test
    void encRowsAreRekeyedFromTheLiveKeyToTheNewKey() throws Exception {
        Files.delete(sideFile);
        insert("default", "domibus.mail.smtp.password", encrypt(liveKey, "  mail-\u00e9 ${literal}  "));
        insert("default", "activeMQ.password", encrypt(liveKey, "broker-secret"));

        assertEquals(2, HarmonyEncryptionKeyRotation.rekeyRows(connection, liveKey, sideFile));
        newKey = KeyMaterial.readFrom(sideFile);
        assertEquals("  mail-\u00e9 ${literal}  ", decrypt(newKey, stored("default", "domibus.mail.smtp.password")));
        assertEquals("broker-secret", decrypt(newKey, stored("default", "activeMQ.password")));
    }

    @Test
    void plainRowsAreLeftUntouched() throws Exception {
        insert("default", "domibus.ui.title.name", "Harmony");

        assertEquals(0, HarmonyEncryptionKeyRotation.rekeyRows(connection, liveKey, sideFile));
        assertEquals("Harmony", stored("default", "domibus.ui.title.name"));
    }

    @Test
    void rerunSkipsRowsAlreadyUnderTheNewKey() throws Exception {
        insert("default", "domibus.mail.smtp.password", encrypt(liveKey, "mail-secret"));
        assertEquals(1, HarmonyEncryptionKeyRotation.rekeyRows(connection, liveKey, sideFile));
        String committed = stored("default", "domibus.mail.smtp.password");

        assertEquals(0, HarmonyEncryptionKeyRotation.rekeyRows(connection, liveKey, sideFile));
        assertEquals(committed, stored("default", "domibus.mail.smtp.password"));
        assertEquals("mail-secret", decrypt(newKey, committed));
    }

    @Test
    void undecryptableRowFailsNamingTheRow() throws Exception {
        Files.delete(sideFile);
        Path liveFile = tempDir.resolve("encrypted.key");
        byte[] liveBytes = Files.readAllBytes(liveFile);
        String readable = encrypt(liveKey, "broker-secret");
        String unreadable = encrypt(randomKey(), "mail-secret");
        insert("default", "activeMQ.password", readable);
        insert("default", "domibus.mail.smtp.password", unreadable);

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> HarmonyEncryptionKeyRotation.rekeyRows(connection, liveKey, sideFile));

        assertTrue(failure.getMessage().contains("domibus.mail.smtp.password"));
        assertTrue(failure.getMessage().contains("domain [default]"));
        assertTrue(failure.getMessage().contains("does not decrypt under the live key"));
        assertFalse(Files.exists(sideFile), "an unreadable row must not establish a pending rotation");
        assertArrayEquals(liveBytes, Files.readAllBytes(liveFile));
        HarmonyEncryptionKeyFile.settleRotationKey(sideFile);
        byte[] sideBytes = Files.readAllBytes(sideFile);
        IllegalStateException resumedFailure = assertThrows(IllegalStateException.class,
                () -> HarmonyEncryptionKeyRotation.rekeyRows(connection, liveKey, sideFile));
        assertTrue(resumedFailure.getMessage().contains("neither the live key nor the rotation key"));
        assertArrayEquals(sideBytes, Files.readAllBytes(sideFile));
        assertEquals(readable, stored("default", "activeMQ.password"));
        assertEquals(unreadable, stored("default", "domibus.mail.smtp.password"));
    }

    @Test
    void domainScopedRowsKeepTheirDomain() throws Exception {
        insert("red", "domibus.mail.smtp.password", encrypt(liveKey, "red-secret"));
        insert("blue", "domibus.mail.smtp.password", encrypt(liveKey, "blue-secret"));

        assertEquals(2, HarmonyEncryptionKeyRotation.rekeyRows(connection, liveKey, sideFile));
        assertEquals("red-secret", decrypt(newKey, stored("red", "domibus.mail.smtp.password")));
        assertEquals("blue-secret", decrypt(newKey, stored("blue", "domibus.mail.smtp.password")));
    }

    @Test
    void aFailedSecondUpdateRollsBackTheFirstAndRestoresAutoCommit() throws Exception {
        String first = encrypt(liveKey, "mail-secret");
        String second = encrypt(liveKey, "broker-secret");
        insert("default", "domibus.mail.smtp.password", first);
        insert("default", "activeMQ.password", second);
        Connection failingConnection = mock(Connection.class, delegatesTo(connection));
        AtomicInteger writes = new AtomicInteger();
        doAnswer(invocation -> {
            PreparedStatement realUpdate = connection.prepareStatement(invocation.getArgument(0));
            PreparedStatement failingUpdate = mock(PreparedStatement.class, delegatesTo(realUpdate));
            doAnswer(call -> {
                if (writes.incrementAndGet() == 2) {
                    throw new SQLException("second update refused");
                }
                return realUpdate.executeUpdate();
            }).when(failingUpdate).executeUpdate();
            return failingUpdate;
        }).when(failingConnection).prepareStatement(anyString());

        SQLException refusal = assertThrows(SQLException.class,
                () -> HarmonyEncryptionKeyRotation.rekeyRows(failingConnection, liveKey, sideFile));

        assertEquals("second update refused", refusal.getMessage());
        assertEquals(2, writes.get());
        assertEquals(first, stored("default", "domibus.mail.smtp.password"));
        assertEquals(second, stored("default", "activeMQ.password"));
        assertTrue(connection.getAutoCommit());
    }

    @Test
    void settleNewKeyWritesTheSideFileOnceAndRerunsReuseIt() throws IOException {
        Path sideFile = tempDir.resolve("encrypted.key.new");
        KeyMaterial settled = HarmonyEncryptionKeyFile.settleRotationKey(sideFile);
        byte[] before = Files.readAllBytes(sideFile);

        KeyMaterial reused = HarmonyEncryptionKeyFile.settleRotationKey(sideFile);

        assertArrayEquals(before, Files.readAllBytes(sideFile));
        assertArrayEquals(settled.key().getEncoded(), reused.key().getEncoded());
        assertArrayEquals(settled.spec().getIV(), KeyMaterial.readFrom(sideFile).spec().getIV());
    }

    @Test
    void theSwapMakesTheSettledKeyLiveAndConsumesTheSideFile() throws IOException {
        Path liveFile = tempDir.resolve("encrypted.key");
        HarmonyEncryptionKeyFile.settleRotationKey(liveFile);
        Path sideFile = HarmonyEncryptionKeyFile.sideFile(liveFile);
        HarmonyEncryptionKeyFile.settleRotationKey(sideFile);
        byte[] settled = Files.readAllBytes(sideFile);

        HarmonyEncryptionKeyFile.publishRotationKey(sideFile, liveFile);

        assertArrayEquals(settled, Files.readAllBytes(liveFile));
        assertFalse(Files.exists(sideFile));
    }

    /** The tool declares its two options: anything else is its own failure line, with no trace and no value. */
    @Test
    void aPasswordGivenAsAnArgumentIsTheToolsOwnFailureAndIsNeverEchoed() {
        assertEquals("Harmony encryption key rotation failed: Unknown option [--db-password]" + System.lineSeparator(),
                failureOf("--db-url", URL, "--db-user", "", "--db-password", "s3cret"));
    }

    /**
     * The invocation the rotation command makes passes the parser, an empty user included, and
     * fails on what comes next.
     */
    @Test
    void theTwoDeclaredOptionsPassTheParserAndTheToolGoesOnToItsKeyDirectory() {
        assertEquals("Harmony encryption key rotation failed: The environment variable HARMONY_ENCRYPTION_KEY_DIR must name "
                + "the directory holding the live encryption key." + System.lineSeparator(), failureOf("--db-url", URL, "--db-user", ""));
    }

    /** Runs the tool under a resolved environment and returns what it printed as its failure. */
    private static String failureOf(String... arguments) {
        PrintStream original = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        try (PrintStream capture = new PrintStream(captured, true, StandardCharsets.UTF_8)) {
            System.setErr(capture);
            assertEquals(HarmonyEncryptionKeyRotation.EXIT_ERROR, HarmonyEncryptionKeyRotation.run(arguments));
        } finally {
            System.setErr(original);
        }
        return captured.toString(StandardCharsets.UTF_8);
    }

    private KeyMaterial randomKey() {
        return new KeyMaterial(crypto.generateSecretKey(), crypto.getSecretKeySpec(crypto.generateIV()));
    }

    private void insert(String domain, String name, String value) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO HARMONY_AP_CONFIG (DOMAIN_CODE, PROPERTY_NAME, PROPERTY_VALUE) VALUES (?, ?, ?)")) {
            statement.setString(1, domain);
            statement.setString(2, name);
            statement.setString(3, value);
            statement.executeUpdate();
        }
    }

    private String stored(String domain, String name) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT PROPERTY_VALUE FROM HARMONY_AP_CONFIG WHERE DOMAIN_CODE = ? AND PROPERTY_NAME = ?")) {
            statement.setString(1, domain);
            statement.setString(2, name);
            try (ResultSet rows = statement.executeQuery()) {
                assertTrue(rows.next());
                return rows.getString(1);
            }
        }
    }

    private String encrypt(KeyMaterial key, String cleartext) {
        return "ENC(" + Base64.encodeBase64String(crypto.encrypt(cleartext.getBytes(StandardCharsets.UTF_8),
                key.key(), key.spec())) + ")";
    }

    private String decrypt(KeyMaterial key, String value) {
        assertTrue(value.startsWith("ENC(") && value.endsWith(")"));
        return crypto.decrypt(Base64.decodeBase64(value.substring(4, value.length() - 1)), key.key(), key.spec());
    }
}
