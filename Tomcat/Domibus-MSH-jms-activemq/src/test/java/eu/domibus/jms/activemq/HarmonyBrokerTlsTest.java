package eu.domibus.jms.activemq;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.property.DomibusPropertyProvider;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.ActiveMQSslConnectionFactory;
import org.apache.activemq.broker.SslContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;

import javax.net.ssl.KeyManager;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.Security;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(JMockitExtension.class)
class HarmonyBrokerTlsTest {
    private static final String SSL = "ssl://a:61617";
    private static final String PASSWORD = "broker-test-identity";

    @Tested
    HarmonyBrokerTls tls;
    @Injectable
    DomibusPropertyProvider properties;
    private ListAppender<ILoggingEvent> emittedLog;

    @BeforeEach
    void captureLog() {
        emittedLog = new ListAppender<>();
        emittedLog.start();
        logger().addAppender(emittedLog);
    }

    @AfterEach
    void releaseLog() {
        logger().detachAppender(emittedLog);
        emittedLog.stop();
    }

    @Test
    void absentModeKeepsThePlainFactoryAndUrl() {
        configured(null, null, null, null);
        ActiveMQConnectionFactory factory = tls.connectionFactory("tcp://a:61616");
        assertEquals(ActiveMQConnectionFactory.class, factory.getClass());
        assertEquals("tcp://a:61616", factory.getBrokerURL());
        assertTrue(emittedLog.list.isEmpty());
    }

    @Test
    void blankModeKeepsTheEmbeddedFactoryAndLogsNothing() {
        configured(" ", null, null, null);
        ActiveMQConnectionFactory factory = tls.connectionFactory("vm://localhost?create=false");
        assertEquals(ActiveMQConnectionFactory.class, factory.getClass());
        assertEquals("vm://localhost?create=false", factory.getBrokerURL());
        assertTrue(emittedLog.list.isEmpty());
    }

    @Test
    void verifyFullTrustsOnlyTheConfiguredCaAndAnnouncesItsCount() throws Exception {
        String ca = fixture("broker-ca-one.pem");
        configured("verify-full", ca, null, null);
        ActiveMQSslConnectionFactory factory = assertInstanceOf(ActiveMQSslConnectionFactory.class, tls.connectionFactory(SSL));
        assertEquals(Set.of("CN=Harmony test broker CA one"), subjects(trustManagers(factory)));
        assertNull(managers(factory, "keyManager"));
        assertEquals(List.of("Message broker connection under TLS posture 'verify-full', trusting the 1 certificate of " + ca), info());
    }

    @Test
    void theFactoryNeverReadsTheManagementCa() throws Exception {
        configured("verify-full", fixture("broker-ca-one.pem"), null, null);
        tls.connectionFactory(SSL);
        new Verifications() {{
            properties.getProperty(ACTIVE_MQ_JMX_TLS_CA_FILE);
            times = 0;
        }};
    }

    @Test
    void verifyCaUsesTheSameTrustAndDisablesOnlyTheNameCheck() throws Exception {
        String ca = fixture("broker-ca-one.pem");
        configured("verify-ca", ca, null, null);
        ActiveMQSslConnectionFactory factory = assertInstanceOf(ActiveMQSslConnectionFactory.class, tls.connectionFactory(SSL));
        assertEquals(Set.of("CN=Harmony test broker CA one"), subjects(trustManagers(factory)));
        assertEquals(SSL + "?verifyHostName=false", factory.getBrokerURL());
        assertEquals(List.of("Message broker connection under TLS posture 'verify-ca', trusting the 1 certificate of " + ca), info());
    }

    @Test
    void aPemBundleTrustsExactlyItsTwoCertificates() throws Exception {
        String ca = fixture("broker-ca-two.pem");
        configured("verify-full", ca, null, null);
        ActiveMQSslConnectionFactory factory = assertInstanceOf(ActiveMQSslConnectionFactory.class, tls.connectionFactory(SSL));
        assertEquals(Set.of("CN=Harmony test broker CA one", "CN=Harmony test broker CA two"), subjects(trustManagers(factory)));
        assertEquals(List.of("Message broker connection under TLS posture 'verify-full', trusting the 2 certificates of " + ca), info());
    }

    @Test
    void absentCaDeliversThePlatformManagersExplicitly() throws Exception {
        configured("verify-full", null, null, null);
        ActiveMQSslConnectionFactory factory = assertInstanceOf(ActiveMQSslConnectionFactory.class, tls.connectionFactory(SSL));
        assertPlatformTrust(factory);
        assertEquals(List.of("Message broker connection under TLS posture 'verify-full', trusting the platform's certificate store"), info());
    }

    @Test
    void anIdentityWithoutACaStillTrustsThePlatform() throws Exception {
        String identity = fixture("broker-identity.p12");
        configured("verify-full", null, identity, PASSWORD);
        ActiveMQSslConnectionFactory factory = assertInstanceOf(ActiveMQSslConnectionFactory.class, tls.connectionFactory(SSL));
        assertPlatformTrust(factory);
        KeyManager[] keys = (KeyManager[]) managers(factory, "keyManager");
        assertNotNull(keys);
        // This is the native wrapper's broken shape when an absent CA is passed as null.
        assertEquals(0, new SslContext(keys, null, null).getTrustManagersAsArray().length);
        assertEquals(List.of("Message broker connection under TLS posture 'verify-full', trusting the platform's certificate store"
                + identityAnnouncement(identity)), info());
    }

    @Test
    void theIdentityLoadsThePrivateKeyAndDescribesTheLoadedMaterial() throws Exception {
        String ca = fixture("broker-ca-one.pem");
        String identity = fixture("broker-identity.p12");
        configured("verify-full", ca, identity, PASSWORD);
        ActiveMQSslConnectionFactory factory = assertInstanceOf(ActiveMQSslConnectionFactory.class, tls.connectionFactory(SSL));
        KeyManager[] managers = (KeyManager[]) managers(factory, "keyManager");
        X509KeyManager key = Arrays.stream(managers).filter(X509KeyManager.class::isInstance)
                .map(X509KeyManager.class::cast).findFirst().orElseThrow();
        assertEquals(Set.of("ap-node-1"), Set.of(key.getClientAliases("RSA", null)));
        assertEquals(List.of("Message broker connection under TLS posture 'verify-full', trusting the 1 certificate of " + ca
                + identityAnnouncement(identity)), info());
    }

    @Test
    void anEmptyCaFileIsRefused() throws Exception {
        String path = fixture("broker-ca-empty.pem");
        configured("verify-full", path, null, null);
        failure("The message broker CA file '" + path + "' contains no certificate");
    }

    @Test
    void aMalformedCaFileIsRefused() throws Exception {
        String path = fixture("broker-ca-malformed.pem");
        configured("verify-full", path, null, null);
        failure("The message broker CA file '" + path + "' cannot be read as PEM certificates:");
    }

    @Test
    void anUnreadableCaFileIsRefused() {
        configured("verify-full", "/nonexistent/broker-ca.pem", null, null);
        failure("The message broker CA file '/nonexistent/broker-ca.pem' cannot be read:");
    }

    @Test
    void theIdentityPathNeedsItsPassword() throws Exception {
        configured("verify-full", null, fixture("broker-identity.p12"), null);
        failure("The message broker identity needs both " + ACTIVE_MQ_TLS_KEY_STORE + " and "
                + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD + ", found only " + ACTIVE_MQ_TLS_KEY_STORE);
    }

    @Test
    void theIdentityPasswordNeedsItsPath() {
        configured("verify-full", null, null, PASSWORD);
        failure("The message broker identity needs both " + ACTIVE_MQ_TLS_KEY_STORE + " and "
                + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD + ", found only " + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);
    }

    @Test
    void anUnreadableIdentityFileIsRefused() {
        configured("verify-full", null, "/nonexistent/broker-identity.p12", PASSWORD);
        failure("The message broker identity file '/nonexistent/broker-identity.p12' cannot be read:");
    }

    @Test
    void aWrongIdentityPasswordIsNeverDisclosed() throws Exception {
        String path = fixture("broker-identity.p12");
        String wrong = "not-the-identity-password";
        configured("verify-full", null, path, wrong);
        String message = failure("The message broker identity file '" + path + "' could not be opened with the configured password:");
        assertFalse(message.contains(wrong));
        assertTrue(emittedLog.list.stream().noneMatch(event -> event.getFormattedMessage().contains(wrong)));
    }

    @Test
    void aCertificateOnlyStoreIsNotAnIdentity() throws Exception {
        String path = fixture("broker-identity-no-key.p12");
        configured("verify-full", null, path, PASSWORD);
        failure("The message broker identity file '" + path + "' holds no private key");
    }

    @Test
    void aSecretKeyEntryIsNotAPrivateKeyIdentity() throws Exception {
        String path = fixture("broker-identity-secret-only.p12");
        configured("verify-full", null, path, PASSWORD);
        failure("The message broker identity file '" + path + "' holds no private key");
    }

    @Test
    void theFactoryDoesNotChangeJvmStoresOrProviders() throws Exception {
        assertNull(System.getProperty("javax.net.ssl.trustStore"));
        assertNull(System.getProperty("javax.net.ssl.keyStore"));
        List<String> before = Arrays.stream(Security.getProviders()).map(provider -> provider.getName()).toList();
        configured("verify-full", fixture("broker-ca-one.pem"), fixture("broker-identity.p12"), PASSWORD);
        tls.connectionFactory(SSL);
        assertNull(System.getProperty("javax.net.ssl.trustStore"));
        assertNull(System.getProperty("javax.net.ssl.keyStore"));
        assertEquals(before, Arrays.stream(Security.getProviders()).map(provider -> provider.getName()).toList());
    }

    @Test
    void theFactoryReceivesTheNormalisedFailoverUrl() {
        configured("verify-full", null, null, null);
        assertEquals("failover:(" + SSL + ")?randomize=false&nested.verifyHostName=true",
                tls.connectionFactory("failover:(" + SSL + ")?randomize=false").getBrokerURL());
    }

    @Test
    void evenDisabledModeRefusesBrokerUrlReentry() {
        configured("disabled", null, null, null);
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> tls.connectionFactory("tcp://a:61616?jms.brokerURL=tcp://b:61616"))
                .getMessage().contains("no option may replace it"));
    }

    private void configured(String mode, String ca, String identity, String password) {
        new Expectations() {{
            properties.getProperty(ACTIVE_MQ_TLS_MODE);
            result = mode;
            properties.getProperty(ACTIVE_MQ_TLS_CA_FILE);
            result = ca;
            minTimes = 0;
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE);
            result = identity;
            minTimes = 0;
            properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);
            result = password;
            minTimes = 0;
        }};
    }

    private String failure(String prefix) {
        String message = assertThrows(IllegalArgumentException.class, () -> tls.connectionFactory(SSL)).getMessage();
        assertTrue(message.startsWith(prefix), message);
        assertTrue(info().isEmpty(), "a refused factory must not announce a successful posture");
        return message;
    }

    private List<String> info() {
        return emittedLog.list.stream().filter(event -> event.getLevel() == Level.INFO)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static String fixture(String name) throws Exception {
        return Path.of(HarmonyBrokerTlsTest.class.getResource(name).toURI()).toString();
    }

    private static String identityAnnouncement(String path) {
        return ", identity file " + path + " loaded with 1 private key entry (CN=ap-node-1, expires 2125-12-08)";
    }

    private static Object managers(ActiveMQSslConnectionFactory factory, String name) throws Exception {
        Field field = ActiveMQSslConnectionFactory.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(factory);
    }

    private static TrustManager[] trustManagers(ActiveMQSslConnectionFactory factory) throws Exception {
        TrustManager[] managers = (TrustManager[]) managers(factory, "trustManager");
        assertNotNull(managers);
        return managers;
    }

    private static X509Certificate[] issuers(TrustManager[] managers) {
        return Arrays.stream(managers).filter(X509TrustManager.class::isInstance)
                .map(X509TrustManager.class::cast).findFirst().orElseThrow().getAcceptedIssuers();
    }

    private static Set<String> subjects(TrustManager[] managers) {
        Set<String> result = new TreeSet<>();
        for (X509Certificate issuer : issuers(managers)) {
            result.add(issuer.getSubjectX500Principal().getName());
        }
        return result;
    }

    private static void assertPlatformTrust(ActiveMQSslConnectionFactory factory) throws Exception {
        TrustManagerFactory platform = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        platform.init((KeyStore) null);
        Set<String> expected = new TreeSet<>();
        Set<String> actual = new TreeSet<>();
        for (X509Certificate certificate : issuers(platform.getTrustManagers())) {
            expected.add(Base64.getEncoder().encodeToString(certificate.getEncoded()));
        }
        for (X509Certificate certificate : issuers(trustManagers(factory))) {
            actual.add(Base64.getEncoder().encodeToString(certificate.getEncoded()));
        }
        assertFalse(expected.isEmpty());
        assertEquals(expected, actual);
    }

    private static Logger logger() {
        return (Logger) LoggerFactory.getLogger(HarmonyBrokerTls.class);
    }
}
