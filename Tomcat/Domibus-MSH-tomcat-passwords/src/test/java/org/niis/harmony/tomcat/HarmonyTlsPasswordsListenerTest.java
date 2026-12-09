package org.niis.harmony.tomcat;

import org.apache.catalina.Lifecycle;
import org.apache.catalina.LifecycleEvent;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.core.StandardServer;
import org.apache.catalina.core.StandardService;
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.SSLHostConfigCertificate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class HarmonyTlsPasswordsListenerTest {

    private static final String HOSTILE_PASSWORD = "A1a 'single \"double $dollar `tick \\back ${SOME_VARIABLE} end";

    @TempDir
    Path tempDir;

    private StandardServer server;

    private SSLHostConfig sslHostConfig;

    private SSLHostConfigCertificate certificate;

    @BeforeEach
    void setUp() {
        server = new StandardServer();
        StandardService service = new StandardService();
        Connector connector = new Connector("HTTP/1.1");
        sslHostConfig = new SSLHostConfig();
        certificate = new SSLHostConfigCertificate(sslHostConfig, SSLHostConfigCertificate.Type.UNDEFINED);
        sslHostConfig.addCertificate(certificate);
        connector.addSslHostConfig(sslHostConfig);
        service.addConnector(connector);
        server.addService(service);
    }

    private HarmonyTlsPasswordsListener listener(Map<String, String> environment) {
        HarmonyTlsPasswordsListener listener = new HarmonyTlsPasswordsListener(environment);
        listener.setKeystorePasswordVariable("KEYSTORE_PASSWORD_VARIABLE");
        listener.setTruststorePasswordVariable("TRUSTSTORE_PASSWORD_VARIABLE");
        listener.setKeyPasswordVariable("KEY_PASSWORD_VARIABLE");
        return listener;
    }

    private void fireBeforeInit(Map<String, String> environment) {
        listener(environment).lifecycleEvent(new LifecycleEvent(server, Lifecycle.BEFORE_INIT_EVENT, null));
    }

    private Path passwordFile(String name, String content) throws IOException {
        Path file = tempDir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void bothPasswordsReachTheParsedConfigurationByteForByte() {
        fireBeforeInit(Map.of(
                "KEYSTORE_PASSWORD_VARIABLE", HOSTILE_PASSWORD,
                "TRUSTSTORE_PASSWORD_VARIABLE", "trust-secret"));

        assertEquals(HOSTILE_PASSWORD, certificate.getCertificateKeystorePassword());
        assertEquals("trust-secret", sslHostConfig.getTruststorePassword());
    }

    @Test
    void anUnsetVariableLeavesTheParsedConfigurationUntouched() {
        fireBeforeInit(Map.of("KEYSTORE_PASSWORD_VARIABLE", "store-secret"));

        assertEquals("store-secret", certificate.getCertificateKeystorePassword());
        assertNull(sslHostConfig.getTruststorePassword());
    }

    @Test
    void otherLifecycleEventsAreNoOps() {
        String untouched = certificate.getCertificateKeystorePassword();

        listener(Map.of("KEYSTORE_PASSWORD_VARIABLE", "store-secret"))
                .lifecycleEvent(new LifecycleEvent(server, Lifecycle.BEFORE_START_EVENT, null));

        assertEquals(untouched, certificate.getCertificateKeystorePassword());
    }

    @Test
    void anEventFromSomethingOtherThanTheServerIsANoOp() {
        Connector other = new Connector("HTTP/1.1");
        String untouched = certificate.getCertificateKeystorePassword();

        listener(Map.of("KEYSTORE_PASSWORD_VARIABLE", "store-secret"))
                .lifecycleEvent(new LifecycleEvent(other, Lifecycle.BEFORE_INIT_EVENT, null));

        assertEquals(untouched, certificate.getCertificateKeystorePassword());
    }

    @Test
    void passwordsDeliveredAsFilesReachTheParsedConfiguration() throws IOException {
        Path keystorePassword = passwordFile("tls-keystore.p12.password", HOSTILE_PASSWORD + "\n");
        Path truststorePassword = passwordFile("tls-truststore.p12.password", "trust-secret\n");

        fireBeforeInit(Map.of(
                "KEYSTORE_PASSWORD_VARIABLE_FILE", keystorePassword.toString(),
                "TRUSTSTORE_PASSWORD_VARIABLE_FILE", truststorePassword.toString()));

        assertEquals(HOSTILE_PASSWORD, certificate.getCertificateKeystorePassword());
        assertEquals("trust-secret", sslHostConfig.getTruststorePassword());
    }

    @Test
    void aPointerThatCannotBeReadAbortsTheStart() {
        // the connector would otherwise initialize with no password and fail later, far from its
        // cause: the refusal has to leave the lifecycle event
        String absent = tempDir.resolve("absent.password").toString();

        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> fireBeforeInit(Map.of("KEYSTORE_PASSWORD_VARIABLE_FILE", absent)));

        assertTrue(refusal.getMessage().contains("KEYSTORE_PASSWORD_VARIABLE_FILE"), refusal.getMessage());
        assertTrue(refusal.getMessage().contains(absent), refusal.getMessage());
    }

    @Test
    void theVariableWinsOverItsFileCompanion() {
        fireBeforeInit(Map.of(
                "KEYSTORE_PASSWORD_VARIABLE", "from-environment",
                "KEYSTORE_PASSWORD_VARIABLE_FILE", "/nonexistent/never-read"));

        assertEquals("from-environment", certificate.getCertificateKeystorePassword());
    }

    @Test
    void anEmptyVariableIsStillTheVariablesAnswer() throws IOException {
        Path keystorePassword = passwordFile("tls-keystore.p12.password", "from-file\n");

        fireBeforeInit(Map.of(
                "KEYSTORE_PASSWORD_VARIABLE", "",
                "KEYSTORE_PASSWORD_VARIABLE_FILE", keystorePassword.toString()));

        assertEquals("", certificate.getCertificateKeystorePassword());
    }

    @Test
    void theFileBesideTheStoreServesWhenNeitherFormIsSet() throws IOException {
        Path keystore = tempDir.resolve("tls-keystore.p12");
        Path truststore = tempDir.resolve("tls-truststore.p12");
        passwordFile("tls-keystore.p12.password", HOSTILE_PASSWORD + "\n");
        passwordFile("tls-truststore.p12.password", "trust-secret\r\n");
        certificate.setCertificateKeystoreFile(keystore.toString());
        sslHostConfig.setTruststoreFile(truststore.toString());

        fireBeforeInit(Map.of());

        assertEquals(HOSTILE_PASSWORD, certificate.getCertificateKeystorePassword());
        assertEquals("trust-secret", sslHostConfig.getTruststorePassword());
    }

    @Test
    void theVariableAndItsCompanionWinOverTheFileBesideTheStoreInThatOrder() throws IOException {
        Path keystore = tempDir.resolve("tls-keystore.p12");
        Path truststore = tempDir.resolve("tls-truststore.p12");
        passwordFile("tls-keystore.p12.password", "beside-keystore\n");
        passwordFile("tls-truststore.p12.password", "beside-truststore\n");
        Path companion = passwordFile("mounted.secret", "from-companion\n");
        certificate.setCertificateKeystoreFile(keystore.toString());
        sslHostConfig.setTruststoreFile(truststore.toString());

        fireBeforeInit(Map.of(
                "KEYSTORE_PASSWORD_VARIABLE", "from-variable",
                "TRUSTSTORE_PASSWORD_VARIABLE_FILE", companion.toString()));

        assertEquals("from-variable", certificate.getCertificateKeystorePassword());
        assertEquals("from-companion", sslHostConfig.getTruststorePassword());
    }

    @Test
    void aBlankFileBesideTheStoreHoldsNoPasswordAndLeavesTheConfigurationUntouched() throws IOException {
        Path keystore = tempDir.resolve("tls-keystore.p12");
        passwordFile("tls-keystore.p12.password", "\n\n");
        certificate.setCertificateKeystoreFile(keystore.toString());
        String untouched = certificate.getCertificateKeystorePassword();

        fireBeforeInit(Map.of());

        assertEquals(untouched, certificate.getCertificateKeystorePassword());
    }

    @Test
    void aFileBesideTheStoreThatCannotBeReadAbortsTheStartNamingThePath() throws IOException {
        Path keystore = tempDir.resolve("tls-keystore.p12");
        Path unreadable = passwordFile("tls-keystore.p12.password", "secret\n");
        Files.setPosixFilePermissions(unreadable, PosixFilePermissions.fromString("---------"));
        assumeFalse(Files.isReadable(unreadable), "this process reads every file, the refusal cannot be shown here");
        certificate.setCertificateKeystoreFile(keystore.toString());

        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> fireBeforeInit(Map.of()));

        assertTrue(refusal.getMessage().contains(unreadable.toString()), refusal.getMessage());
    }

    @Test
    void aDeclaredKeyPasswordReachesTheCertificateByteForByte() {
        fireBeforeInit(Map.of(
                "KEYSTORE_PASSWORD_VARIABLE", "store-secret",
                "KEY_PASSWORD_VARIABLE", HOSTILE_PASSWORD));

        assertEquals("store-secret", certificate.getCertificateKeystorePassword());
        assertEquals(HOSTILE_PASSWORD, certificate.getCertificateKeyPassword());
    }

    @Test
    void aKeyPasswordDeliveredAsAFileReachesTheCertificate() throws IOException {
        Path keyPassword = passwordFile("mounted.secret", HOSTILE_PASSWORD + "\n");

        fireBeforeInit(Map.of("KEY_PASSWORD_VARIABLE_FILE", keyPassword.toString()));

        assertEquals(HOSTILE_PASSWORD, certificate.getCertificateKeyPassword());
    }

    @Test
    void anUndeclaredKeyPasswordLeavesTheKeyToTheKeystorePasswordWhateverLiesBesideTheStore() throws IOException {
        Path keystore = tempDir.resolve("tls-keystore.p12");
        passwordFile("tls-keystore.p12.password", "beside-keystore\n");
        passwordFile("tls-keystore.p12.key.password", "beside-key\n");
        certificate.setCertificateKeystoreFile(keystore.toString());

        fireBeforeInit(Map.of());

        assertEquals("beside-keystore", certificate.getCertificateKeystorePassword());
        assertNull(certificate.getCertificateKeyPassword());
    }

    @Test
    void interiorLineBreaksAreValueContent() throws IOException {
        Path keystorePassword = passwordFile("tls-keystore.p12.password", "first\nsecond\n\n");
        Path truststorePassword = passwordFile("tls-truststore.p12.password", "trust-secret\r\n");

        fireBeforeInit(Map.of(
                "KEYSTORE_PASSWORD_VARIABLE_FILE", keystorePassword.toString(),
                "TRUSTSTORE_PASSWORD_VARIABLE_FILE", truststorePassword.toString()));

        assertEquals("first\nsecond", certificate.getCertificateKeystorePassword());
        assertEquals("trust-secret", sslHostConfig.getTruststorePassword());
    }
}
