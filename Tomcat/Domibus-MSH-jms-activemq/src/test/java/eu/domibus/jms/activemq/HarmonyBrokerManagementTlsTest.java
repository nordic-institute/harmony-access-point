package eu.domibus.jms.activemq;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.property.DomibusPropertyProvider;
import mockit.Delegate;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import javax.management.remote.JMXConnector;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.rmi.ssl.SslRMIClientSocketFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.Provider;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(JMockitExtension.class)
class HarmonyBrokerManagementTlsTest {
    private static final String ACCOUNT = "harmony-ap";
    private static final String PASSWORD = "jmx-test-password";
    private static final String IDENTITY_PASSWORD = "broker-test-identity";
    private static final String AGENT_URL = "service:jmx:rmi:///jndi/rmi://broker.example:1199/jmxrmi";
    private static final String ANNOUNCEMENT = "Message broker management channel under mutual TLS on runtime '"
            + Runtime.version() + "', trusting the platform's certificate store";

    @Tested
    HarmonyBrokerManagementTls tls;
    @Injectable
    DomibusPropertyProvider properties;
    private ListAppender<ILoggingEvent> emittedLog;
    private Level previousLevel;
    private SSLContext previousDefault;
    private List<String> urlEntries = List.of(AGENT_URL);
    @TempDir
    Path temporary;

    @BeforeEach
    void captureLogAndDefaultContext() throws Exception {
        emittedLog = new ListAppender<>();
        emittedLog.start();
        previousLevel = logger().getLevel();
        logger().setLevel(Level.DEBUG);
        logger().addAppender(emittedLog);
        previousDefault = SSLContext.getDefault();
    }

    @AfterEach
    void releaseLogAndDefaultContext() {
        SSLContext.setDefault(previousDefault);
        logger().detachAppender(emittedLog);
        logger().setLevel(previousLevel);
        emittedLog.stop();
    }

    @Test
    void anAbsentModeInstallsNothing() throws Exception {
        configured(null, null, null, null, null, null);
        tls.initialise();
        assertNothingInstalled();
    }

    @Test
    void aBlankModeInstallsNothing() throws Exception {
        configured(" ", null, null, null, null, null);
        tls.initialise();
        assertNothingInstalled();
    }

    @Test
    void disabledWithoutAPairAnswersNoMapAndWithAnAllSpacePasswordAnswersTheMap() {
        configured("disabled", null, null, null, null, null);
        tls.initialise();
        assertNothingInstalled();
        assertNull(tls.environment(null, null));
        assertNull(tls.environment(ACCOUNT, ""));
        assertArrayEquals(new String[]{ACCOUNT, " "}, (String[]) tls.environment(ACCOUNT, " ").get(JMXConnector.CREDENTIALS));
        assertEquals(List.of("Using JMX without authentication", "Using JMX without authentication",
                "Using JMX authentication with username [harmony-ap]"), debug());
    }

    @Test
    void disabledWithCredentialsAnswersTheCredentialsAloneAndLogsTheOldSentence() {
        configured("disabled", null, null, null, null, null);
        tls.initialise();
        assertNothingInstalled();
        Map<String, Object> environment = tls.environment(ACCOUNT, PASSWORD);
        assertEquals(1, environment.size());
        assertArrayEquals(new String[]{ACCOUNT, PASSWORD}, (String[]) environment.get(JMXConnector.CREDENTIALS));
        assertEquals(List.of("Using JMX authentication with username [harmony-ap]"), debug());
    }

    @Test
    void anUnknownModeIsRefusedBeforeAnyRead() {
        configured("unknown", ACCOUNT, PASSWORD, null, null, null);
        refused("The message broker management TLS mode 'unknown' is not one of disabled, mutual, verify-full");
        new Verifications() {{
            properties.getProperty(ACTIVE_MQ_JMX_USER);
            times = 0;
        }};
    }

    @Test
    void mutualInstallsTheDefaultContextAndBuildsTheProtectedMap() throws Exception {
        String identity = fixture("broker-identity.p12");
        configured("mutual", ACCOUNT, PASSWORD, identity, IDENTITY_PASSWORD, null);
        String trustStoreBefore = System.getProperty("javax.net.ssl.trustStore");
        String keyStoreBefore = System.getProperty("javax.net.ssl.keyStore");
        List<String> providersBefore = Arrays.stream(Security.getProviders()).map(Provider::getName).toList();
        tls.initialise();
        assertEquals(trustStoreBefore, System.getProperty("javax.net.ssl.trustStore"));
        assertEquals(keyStoreBefore, System.getProperty("javax.net.ssl.keyStore"));
        assertEquals(providersBefore, Arrays.stream(Security.getProviders()).map(Provider::getName).toList());
        assertNotSame(previousDefault, SSLContext.getDefault());
        assertEquals("TLS", SSLContext.getDefault().getProtocol());
        Map<String, Object> environment = tls.environment(ACCOUNT, PASSWORD);
        assertEquals(3, environment.size());
        assertArrayEquals(new String[]{ACCOUNT, PASSWORD}, (String[]) environment.get(JMXConnector.CREDENTIALS));
        assertInstanceOf(SslRMIClientSocketFactory.class, environment.get("com.sun.jndi.rmi.factory.socket"));
        assertEquals("true", environment.get("jmx.remote.x.check.stub"));
        assertSame(environment.get("com.sun.jndi.rmi.factory.socket"),
                tls.environment(ACCOUNT, PASSWORD).get("com.sun.jndi.rmi.factory.socket"));
        assertEquals(List.of(ANNOUNCEMENT + ", identity file " + identity
                + " loaded with 1 private key entry (CN=ap-node-1, expires 2125-12-08)"), info());
    }

    @Test
    void mutualWithACaTrustsItBesideThePlatformAndAnnouncesIt() throws Exception {
        String identity = fixture("broker-identity.p12");
        String ca = fixture("broker-ca-one.pem");
        configured("mutual", ACCOUNT, PASSWORD, identity, IDENTITY_PASSWORD, ca);
        tls.initialise();
        assertNotSame(previousDefault, SSLContext.getDefault());
        assertEquals(List.of(ANNOUNCEMENT + " and the 1 certificate of " + ca + ", identity file " + identity
                + " loaded with 1 private key entry (CN=ap-node-1, expires 2125-12-08)"), info());
    }

    @Test
    void mutualNeverReadsTheOpenWireCa() throws Exception {
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, fixture("broker-ca-one.pem"));
        tls.initialise();
        new Verifications() {{
            properties.getProperty(ACTIVE_MQ_TLS_CA_FILE);
            times = 0;
        }};
    }

    @Test
    void anEmptyManagementCaIsRefused() throws Exception {
        String ca = fixture("broker-ca-empty.pem");
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, ca);
        String sentence = "The message broker CA file '" + ca + "' contains no certificate";
        assertEquals(sentence, refused(sentence));
    }

    @Test
    void aMalformedManagementCaIsRefused() throws Exception {
        String ca = fixture("broker-ca-malformed.pem");
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, ca);
        refused("The message broker CA file '" + ca + "' cannot be read as PEM certificates:");
    }

    @Test
    void anUnreadableManagementCaIsRefused() throws Exception {
        String ca = temporary.resolve("absent.pem").toString();
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, ca);
        refused("The message broker CA file '" + ca + "' cannot be read:");
    }

    @Test
    void theInstalledContextTrustsTheManagementCa() throws Exception {
        Path ca = temporary.resolve("server.pem");
        Files.writeString(ca, "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(identityCertificate().getEncoded())
                + "\n-----END CERTIFICATE-----\n", StandardCharsets.US_ASCII);
        String identity = fixture("broker-identity.p12");
        configured("mutual", ACCOUNT, PASSWORD, identity, IDENTITY_PASSWORD, ca.toString());
        // The fixture carries no DNS name, so this trust witness sets no endpoint identification.
        try (LoopbackTlsServer server = new LoopbackTlsServer(identity, IDENTITY_PASSWORD)) {
            assertThrows(SSLHandshakeException.class, server::peer);
            tls.initialise();
            assertEquals("CN=ap-node-1", server.peer());
        }
    }

    @Test
    void verifyFullNegotiatesTlsWithoutReadingAClientIdentity() throws Exception {
        Path ca = temporary.resolve("server.pem");
        Files.writeString(ca, "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(identityCertificate().getEncoded())
                + "\n-----END CERTIFICATE-----\n", StandardCharsets.US_ASCII);
        configured("verify-full", ACCOUNT, PASSWORD, null, null, ca.toString());
        try (LoopbackTlsServer server = new LoopbackTlsServer(fixture("broker-identity.p12"), IDENTITY_PASSWORD)) {
            assertThrows(SSLHandshakeException.class, server::peer);
            tls.initialise();
            assertEquals("CN=ap-node-1", server.peer());
        }
        Map<String, Object> environment = tls.environment(ACCOUNT, PASSWORD);
        assertInstanceOf(SslRMIClientSocketFactory.class, environment.get("com.sun.jndi.rmi.factory.socket"));
        assertEquals("true", environment.get("jmx.remote.x.check.stub"));
        new Verifications() {{
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE); times = 0;
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD); times = 0;
        }};
    }

    @Test
    void theInstalledContextFollowsTheControlledPlatformTrustWithAndWithoutAManagementCa() throws Exception {
        Path serverTrust = trustStore("server-trust.p12", identityCertificate());
        String ca = fixture("broker-ca-one.pem");
        Certificate foreign;
        try (var input = Files.newInputStream(Path.of(ca))) {
            foreign = CertificateFactory.getInstance("X.509").generateCertificate(input);
        }
        Path foreignTrust = trustStore("foreign-trust.p12", foreign);
        platformVerdict("foreign", foreignTrust, null, "verdict=trust-rejected");
        platformVerdict("platform", serverTrust, null, "verdict=accepted peer=CN=ap-node-1");
        platformVerdict("platform-and-ca", serverTrust, ca, "verdict=accepted peer=CN=ap-node-1");
    }

    private Certificate identityCertificate() throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(Path.of(fixture("broker-identity.p12")))) {
            store.load(input, IDENTITY_PASSWORD.toCharArray());
        }
        return store.getCertificate("ap-node-1");
    }

    private Path trustStore(String name, Certificate certificate) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null);
        store.setCertificateEntry("server", certificate);
        Path path = temporary.resolve(name);
        try (var output = Files.newOutputStream(path)) {
            store.store(output, IDENTITY_PASSWORD.toCharArray());
        }
        return path;
    }

    private void platformVerdict(String name, Path trust, String ca, String expected) throws Exception {
        var command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Djavax.net.ssl.trustStore=" + trust,
                "-Djavax.net.ssl.trustStorePassword=" + IDENTITY_PASSWORD,
                "-cp", System.getProperty("java.class.path"), PlatformTrustHarness.class.getName(),
                fixture("broker-identity.p12"), IDENTITY_PASSWORD));
        if (ca != null) {
            command.add(ca);
        }
        Path output = temporary.resolve(name + ".log");
        Process child = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        boolean finished;
        try {
            finished = child.waitFor(60, TimeUnit.SECONDS);
        } finally {
            if (child.isAlive()) {
                child.destroyForcibly();
                child.waitFor(10, TimeUnit.SECONDS);
            }
        }
        String log = Files.readString(output);
        System.out.print(log);
        assertTrue(finished, "platform harness timed out: " + log);
        assertEquals(0, child.exitValue(), log);
        assertEquals(List.of(expected), log.lines().filter(line -> line.startsWith("verdict=")).toList(), log);
    }

    @Test
    void theRuntimeFloorRefusesOtherFamiliesAndOlderUpdates() {
        for (String refused : List.of("21.0.6", "21.0.9", "21.0.10-ea", "22.0.1", "17.0.12")) {
            String message = assertThrows(IllegalArgumentException.class,
                    () -> HarmonyBrokerManagementTls.requireSupportedRuntime(Runtime.Version.parse(refused))).getMessage();
            assertEquals("The message broker management channel under TLS needs a Java 21 runtime at 21.0.10 or later,"
                    + " whose RMI client verifies the broker's host name, found '" + refused + "'", message);
        }
        for (String accepted : List.of("21.0.10", "21.0.10+7-LTS", "21.0.12+8-Ubuntu-124.04", "21.1")) {
            assertDoesNotThrow(() -> HarmonyBrokerManagementTls.requireSupportedRuntime(Runtime.Version.parse(accepted)));
        }
    }

    @Test
    void mutualNeedsAnAccount() throws Exception {
        configured("mutual", " ", PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, null);
        refused("The message broker management channel under TLS needs an account in " + ACTIVE_MQ_JMX_USER);
    }

    @Test
    void mutualNeedsANonemptyPassword() throws Exception {
        configured("mutual", ACCOUNT, "", fixture("broker-identity.p12"), IDENTITY_PASSWORD, null);
        refused("The message broker management channel under TLS needs a nonempty " + ACTIVE_MQ_JMX_PASSWORD);
    }

    @Test
    void mutualNeedsTheIdentity() {
        configured("mutual", ACCOUNT, PASSWORD, null, null, null);
        refused("The message broker management channel under TLS needs the client identity in "
                + ACTIVE_MQ_TLS_KEY_STORE + " and " + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);
    }

    @Test
    void anIdentityPathWithoutItsPasswordMeetsTheLoaderSentence() throws Exception {
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), null, null);
        refused("The message broker identity needs both " + ACTIVE_MQ_TLS_KEY_STORE + " and "
                + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD + ", found only " + ACTIVE_MQ_TLS_KEY_STORE);
    }

    @Test
    void aWrongIdentityPasswordIsNeverDisclosed() throws Exception {
        String path = fixture("broker-identity.p12");
        String wrong = "not-the-identity-password";
        configured("mutual", ACCOUNT, PASSWORD, path, wrong, null);
        String message = refused("The message broker identity file '" + path + "' could not be opened with the configured password:");
        assertFalse(message.contains(wrong));
        assertTrue(emittedLog.list.stream().noneMatch(event -> event.getFormattedMessage().contains(wrong)));
    }

    @Test
    void aCertificateOnlyStoreIsRefused() throws Exception {
        String path = fixture("broker-identity-no-key.p12");
        configured("mutual", ACCOUNT, PASSWORD, path, IDENTITY_PASSWORD, null);
        refused("The message broker identity file '" + path + "' holds no private key");
    }

    @Test
    void anAllSpacePasswordAndPlaceholderLiteralsReachTheMapUnchangedUnderMutual() throws Exception {
        configured("mutual", ACCOUNT, "   ", fixture("broker-identity.p12"), IDENTITY_PASSWORD, null);
        tls.initialise();
        assertLiteralsReachTheMapUnchanged();
    }

    @Test
    void anAllSpacePasswordAndPlaceholderLiteralsReachTheMapUnchangedUnderDisabled() {
        configured("disabled", null, null, null, null, null);
        tls.initialise();
        assertLiteralsReachTheMapUnchanged();
    }

    private void assertLiteralsReachTheMapUnchanged() {
        for (String password : List.of("   ", "${not-a-placeholder}", "#{not-spel}")) {
            assertArrayEquals(new String[]{ACCOUNT, password},
                    (String[]) tls.environment(ACCOUNT, password).get(JMXConnector.CREDENTIALS));
        }
    }

    @Test
    void theAgentUrlGrammarAcceptsTheAgentForms() throws Exception {
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, null);
        urlEntries = List.of(AGENT_URL,
                "service:jmx:rmi:///jndi/rmi://broker.example/jmxrmi",
                "service:jmx:rmi:///jndi/rmi://[2001:db8::1]:1199/jmxrmi");
        tls.initialise();
        assertNotSame(previousDefault, SSLContext.getDefault());
    }

    @Test
    void theAgentUrlGrammarRefusesEveryOtherFormByPosition() throws Exception {
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, null);
        for (String entry : List.of(
                "service:jmx:rmi://broker.example:1199/stub/abc",
                "service:jmx:rmi:///jndi/ldap://broker.example/jmxrmi",
                "service:jmx:rmi:///jndi/rmi://broker.example:1199/jmxrmi?x=1",
                "service:jmx:rmi:///jndi/rmi://broker.example:1199/jmxrmi#f",
                "service:jmx:rmi:///jndi/rmi://broker.example:1199/other",
                "service:jmx:iiop:///jndi/rmi://broker.example:1199/jmxrmi",
                "not-a-url")) {
            urlEntries = List.of(entry);
            IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class, () -> tls.initialise(), entry);
            assertEquals(urlSentence(1, 1), refusal.getMessage());
            assertNull(refusal.getCause());
        }
        urlEntries = List.of(AGENT_URL, "service:jmx:rmi:///jndi/rmi://broker.example:1199/other");
        assertEquals(urlSentence(2, 2), assertThrows(IllegalArgumentException.class, () -> tls.initialise()).getMessage());
        assertNothingInstalled();
    }

    @Test
    void aCredentialedEntryIsRefusedWithoutDisclosingIt() throws Exception {
        configured("mutual", ACCOUNT, PASSWORD, fixture("broker-identity.p12"), IDENTITY_PASSWORD, null);
        String entry = "service:jmx:rmi:///jndi/rmi://user:pw@broker.example:1199/jmxrmi";
        urlEntries = List.of(entry);
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class, () -> tls.initialise());
        assertEquals(urlSentence(1, 1), refusal.getMessage());
        assertNull(refusal.getCause());
        assertFalse(refusal.getMessage().contains("pw"));
        assertTrue(emittedLog.list.stream().map(ILoggingEvent::getFormattedMessage)
                .noneMatch(line -> line.contains("pw") || line.contains(entry)));
        assertNothingInstalled();
    }

    @Test
    void disabledReadsNoneOfTheProtectedPrerequisites() {
        configured("disabled", null, null, null, null, null);
        urlEntries = List.of("service:jmx:rmi://broker.example:1199/stub/garbage");
        tls.initialise();
        assertNothingInstalled();
        assertNull(tls.environment(null, null));
        new Verifications() {{
            properties.getProperty(ACTIVE_MQ_JMX_USER);
            times = 0;
            properties.getProperty(ACTIVE_MQ_JMX_PASSWORD);
            times = 0;
            properties.getCommaSeparatedPropertyValues(ACTIVE_MQ_JMXURL);
            times = 0;
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE);
            times = 0;
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);
            times = 0;
            properties.getProperty(ACTIVE_MQ_JMX_TLS_CA_FILE);
            times = 0;
        }};
    }

    private void configured(String mode, String account, String password, String identity, String identityPassword, String caFile) {
        new Expectations() {{
            properties.getProperty(ACTIVE_MQ_JMX_TLS_MODE);
            result = mode;
            properties.getProperty(ACTIVE_MQ_JMX_USER);
            result = account;
            minTimes = 0;
            properties.getProperty(ACTIVE_MQ_JMX_PASSWORD);
            result = password;
            minTimes = 0;
            properties.getCommaSeparatedPropertyValues(ACTIVE_MQ_JMXURL);
            result = new Delegate<List<String>>() {
                @SuppressWarnings("unused")
                List<String> entries(String name) {
                    return urlEntries;
                }
            };
            minTimes = 0;
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE);
            result = identity;
            minTimes = 0;
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);
            result = identityPassword;
            minTimes = 0;
            properties.getProperty(ACTIVE_MQ_JMX_TLS_CA_FILE);
            result = caFile;
            minTimes = 0;
        }};
    }

    private String refused(String prefix) {
        String message = assertThrows(IllegalArgumentException.class, () -> tls.initialise()).getMessage();
        assertTrue(message.startsWith(prefix), message);
        assertNothingInstalled();
        return message;
    }

    private void assertNothingInstalled() {
        try {
            assertSame(previousDefault, SSLContext.getDefault());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        assertTrue(info().isEmpty(), "nothing installed must announce nothing");
    }

    private static String urlSentence(int position, int total) {
        return "The message broker management channel under TLS needs every " + ACTIVE_MQ_JMXURL
                + " entry of the form service:jmx:rmi:///jndi/rmi://host[:port]/jmxrmi, entry " + position + " of " + total + " is not";
    }

    private List<String> info() {
        return emittedLog.list.stream().filter(event -> event.getLevel() == Level.INFO)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    private List<String> debug() {
        return emittedLog.list.stream().filter(event -> event.getLevel() == Level.DEBUG)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static String fixture(String name) throws Exception {
        return Path.of(HarmonyBrokerManagementTlsTest.class.getResource(name).toURI()).toString();
    }

    private static Logger logger() {
        return (Logger) LoggerFactory.getLogger(HarmonyBrokerManagementTls.class);
    }
}
