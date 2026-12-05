package eu.domibus.jms.activemq;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.ActiveMQSslConnectionFactory;
import org.apache.activemq.transport.tcp.SslTransport;
import org.apache.activemq.util.IntrospectionSupport;
import org.apache.activemq.util.URISupport;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLSocketFactory;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static eu.domibus.jms.activemq.HarmonyBrokerTlsMode.*;
import static org.junit.jupiter.api.Assertions.*;

class HarmonyBrokerUrlTest {
    private static final String SSL = "ssl://a:61617";
    private static final String LIST = "failover:(" + SSL + ",ssl://b:61617)";

    @Test
    void nativeFormsCarryTheModeAndAreIdempotent() throws Exception {
        for (HarmonyBrokerTlsMode mode : List.of(VERIFY_FULL, VERIFY_CA)) {
            String word = mode.hostNameWord();
            canonical(LIST, LIST + "?nested.verifyHostName=" + word, mode);
            canonical("failover:ssl://a:61617,ssl://b:61617", LIST + "?nested.verifyHostName=" + word, mode);
            canonical(LIST + "?randomize=false", LIST + "?randomize=false&nested.verifyHostName=" + word, mode);
            canonical(SSL, SSL + "?verifyHostName=" + word, mode);
            canonical("nio+ssl://a:61617", "nio+ssl://a:61617?verifyHostName=" + word, mode);
        }
    }

    @Test
    void composedAndCoherentWordsAreFixedPoints() throws Exception {
        String composed = "failover:(" + SSL + ")?randomize=false&nested.verifyHostName=true";
        canonical(composed, composed, VERIFY_FULL);
        String folded = "failover:(" + SSL + "?VerifyHostName=TRUE)";
        canonical(folded, folded + "?nested.verifyHostName=true", VERIFY_FULL);
        canonical(SSL + "?verifyHostName=TRUE", SSL + "?verifyHostName=TRUE", VERIFY_FULL);
    }

    @Test
    void everyContradictoryHostnameSpellingIsRefused() {
        for (String name : List.of("verifyHostName", "VerifyHostName", "socket.verifyHostName")) {
            refused(SSL + "?" + name + "=false", VERIFY_FULL, name + "=false");
            refused(SSL + "?" + name + "=true", VERIFY_CA, name + "=true");
        }
        for (String name : List.of("verifyHostName", "socket.verifyHostName")) {
            refused("failover:(" + SSL + ")?nested." + name + "=false", VERIFY_FULL, name + "=false");
        }
    }

    @Test
    void socketSpellingIsReconciledWhetherTheCarrierAlreadyExists() throws Exception {
        String expected = "failover:(" + SSL + ")?nested.verifyHostName=true";
        canonical("failover:(" + SSL + "?socket.verifyHostName=true)", expected, VERIFY_FULL);
        canonical("failover:(" + SSL + "?socket.verifyHostName=true)?nested.verifyHostName=true", expected, VERIFY_FULL);
        canonical("failover:(" + SSL + ")?nested.socket.verifyHostName=true", expected, VERIFY_FULL);
        canonical("failover:(" + SSL + ")?nested.socket.verifyHostName=true&nested.verifyHostName=true", expected, VERIFY_FULL);
    }

    @Test
    void reconciliationPreservesEffectiveOptionsAndInitialisesTheRealSocket() throws Exception {
        String priority = "ssl://b:61617?socket.verifyHostName=true&wireFormat.maxInactivityDuration=0";
        String rawPriority = "failover:(" + SSL + ")?priorityURIs=" + encoded(priority);
        String rebuiltPriority = "ssl://b:61617?wireFormat.maxInactivityDuration=0";
        String[][] pairs = {
                {SSL + "?socket.verifyHostName=true", SSL + "?verifyHostName=true"},
                {SSL + "?socket.verifyHostName=true&verifyHostName=true", SSL + "?verifyHostName=true"},
                {SSL + "?socket.verifyHostName=true%26wireFormat.maxInactivityDuration%3D0",
                        SSL + "?wireFormat.maxInactivityDuration=0&verifyHostName=true"},
                {SSL + "?socket.verifyHostName=true&a%20b", SSL + "?a%20b&verifyHostName=true"},
                {SSL + "?socket.verifyHostName=true&x=a%2520b%2525", SSL + "?x=a%2Bb%2525&verifyHostName=true"},
                {rawPriority, "failover:(" + SSL + ")?priorityURIs=" + encoded(rebuiltPriority) + "&nested.verifyHostName=true"},
                {"failover:(" + SSL + "?socket.verifyHostName=true)?nested.verifyHostName=true",
                        "failover:(" + SSL + ")?nested.verifyHostName=true"},
                {"failover:(" + SSL + ")?nested.socket.verifyHostName=true",
                        "failover:(" + SSL + ")?nested.verifyHostName=true"}
        };
        for (String[] pair : pairs) {
            canonical(pair[0], pair[1], VERIFY_FULL);
            assertEquals(withoutHostname(effectiveDestinations(pair[0])), withoutHostname(effectiveDestinations(pair[1])), pair[0]);
            for (URI endpoint : effectiveDestinations(pair[1])) {
                assertDoesNotThrow(() -> initialise(endpoint), endpoint.toString());
            }
        }
        assertTrue(URISupport.parseParameters(URI.create(pairs[3][1])).containsKey("a b"));
        assertNull(URISupport.parseParameters(URI.create(pairs[3][1])).get("a b"));
        assertEquals("a b%", URISupport.parseParameters(URI.create(pairs[4][1])).get("x"));
        IllegalArgumentException raw = assertThrows(IllegalArgumentException.class,
                () -> initialise(URI.create(SSL + "?socket.verifyHostName=true&verifyHostName=true")));
        assertTrue(raw.getMessage().contains("Invalid socket parameters"));
        String unreconciled = rawPriority + "&nested.verifyHostName=true";
        IllegalArgumentException backup = assertThrows(IllegalArgumentException.class,
                () -> initialise(effectiveDestinations(unreconciled).get(1)));
        assertTrue(backup.getMessage().contains("Invalid socket parameters"));
    }

    @Test
    void topologySwitchesRemainOperatorOptions() throws Exception {
        for (String option : List.of("updateURIsSupported=true", "updateURIsSupported=false", "reconnectSupported=false")) {
            String input = "failover:(" + SSL + ")?" + option;
            canonical(input, input + "&nested.verifyHostName=true", VERIFY_FULL);
        }
        refused("failover:(" + SSL + ")?updateURIsURL=/tmp/list", VERIFY_FULL, "never an external list");
        String plain = "failover:(tcp://a:61616)?updateURIsURL=/tmp/list";
        assertEquals(plain, HarmonyBrokerUrl.normalise(plain, DISABLED));
    }

    @Test
    void schemesAndPriorityDestinationsMustMatchThePosture() throws Exception {
        refused("tcp://a:61616", VERIFY_FULL, "found 'tcp://a:61616'");
        refused("nio://a:61616", VERIFY_CA, "needs every endpoint");
        refused(SSL, DISABLED, "admits no TLS endpoint");
        refused("failover:(" + SSL + ")", DISABLED, "admits no TLS endpoint");
        for (String plain : List.of("tcp://a:61616", "vm://localhost?create=false", "failover:(tcp://a:61616)?randomize=false")) {
            assertEquals(plain, HarmonyBrokerUrl.normalise(plain, DISABLED));
        }
        String priority = "failover:(" + SSL + ")?priorityURIs=ssl://c:61617";
        canonical(priority, priority + "&nested.verifyHostName=true", VERIFY_FULL);
        refused("failover:(" + SSL + ")?priorityURIs=tcp://c:61616", VERIFY_FULL, "tcp://c:61616");
        for (String scheme : List.of("fanout", "discovery", "static", "vm", "auto", "auto+ssl", "mock", "udp", "multicast")) {
            refused(scheme + "://a:61617", VERIFY_FULL, "found the scheme '" + scheme + "'");
        }
        refused("failover:(failover:(" + SSL + "))", VERIFY_FULL, "found the scheme 'failover'");
    }

    @Test
    void reservedFactorySettersAreRefusedBeforeTheyCanRun() {
        for (String name : List.of("trustStore", "trustStorePassword", "trustStoreType",
                "keyStore", "keyStorePassword", "keyStoreType", "keyStoreKeyPassword")) {
            String family = name.startsWith("trust") ? "activeMQ.tls.caFile" : "activeMQ.tls.keyStore";
            for (String base : List.of(SSL, "failover:(" + SSL + ")")) {
                refused(base + "?jms." + name + "=pkcs12", VERIFY_FULL, "carries 'jms." + name + "':");
                refused(base + "?jms." + name + "=pkcs12", VERIFY_CA, family);
            }
        }
        refused(SSL + "?jms.TrustStore=/tmp/x", VERIFY_FULL, "carries 'jms.TrustStore'");
        refused(SSL + "?jms%252EtrustStore=/tmp/x", VERIFY_FULL, "carries 'jms.trustStore'");
        for (HarmonyBrokerTlsMode mode : List.of(VERIFY_FULL, DISABLED)) {
            String scheme = mode.verifies() ? SSL : "tcp://a:61616";
            refused(scheme + "?jms.brokerURL=ssl%3A%2F%2Fb%3A61617", mode, "no option may replace it");
            refused(scheme + "?jms.brokerURL=" + scheme + "/other", mode, "no option may replace it");
            refused("failover:(" + scheme + ")?jms.BrokerURL=" + scheme, mode, "carries 'jms.BrokerURL'");
        }
    }

    @Test
    void finalStateCheckReadsTheRealFactoryAndComparesThePath() throws Exception {
        ActiveMQSslConnectionFactory raw = new ActiveMQSslConnectionFactory();
        raw.setBrokerURL(SSL + "?jms%252EtrustStore=/tmp/x");
        assertEquals("/tmp/x", raw.getTrustStore());
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> HarmonyBrokerUrl.verifyFinalState(raw, SSL, VERIFY_FULL)).getMessage().contains("sets the message broker trust store"));
        ActiveMQSslConnectionFactory identity = new ActiveMQSslConnectionFactory();
        identity.setBrokerURL(SSL);
        identity.setKeyStore("/tmp/identity");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> HarmonyBrokerUrl.verifyFinalState(identity, SSL, VERIFY_FULL)).getMessage().contains("sets the message broker identity"));
        ActiveMQConnectionFactory replaced = new ActiveMQConnectionFactory();
        replaced.setBrokerURL("tcp://a:61616/other");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> HarmonyBrokerUrl.verifyFinalState(replaced, "tcp://a:61616", DISABLED)).getMessage().contains("replaces the broker URL"));
        String input = SSL + "?jms.prefetchPolicy.all=100";
        String normal = HarmonyBrokerUrl.normalise(input, VERIFY_FULL);
        assertEquals(input + "&verifyHostName=true", normal);
        ActiveMQSslConnectionFactory factory = new ActiveMQSslConnectionFactory();
        factory.setBrokerURL(normal);
        assertNull(factory.getTrustStore());
        assertEquals(100, factory.getPrefetchPolicy().getQueuePrefetch());
        assertFalse(factory.getBrokerURL().contains("jms.prefetchPolicy"));
        assertDoesNotThrow(() -> HarmonyBrokerUrl.verifyFinalState(factory, input, VERIFY_FULL));
        String outer = "failover:(" + SSL + ")?jms.prefetchPolicy.all=100";
        canonical(outer, outer + "&nested.verifyHostName=true", VERIFY_FULL);
    }

    @Test
    void unknownFactoryOptionsStayForTheNativeConnectTimeRefusal() throws Exception {
        for (String input : List.of(SSL + "?jms.trustSTORE=/tmp/x",
                "failover:(" + SSL + ")?jms%252EtrustStore=/tmp/x")) {
            String normal = HarmonyBrokerUrl.normalise(input, VERIFY_FULL);
            ActiveMQSslConnectionFactory factory = new ActiveMQSslConnectionFactory();
            factory.setBrokerURL(normal);
            HarmonyBrokerUrl.verifyFinalState(factory, input, VERIFY_FULL);
            assertNull(factory.getTrustStore());
            Map<String, String> options = input.startsWith("failover:")
                    ? URISupport.parseComposite(URI.create(factory.getBrokerURL())).getParameters()
                    : URISupport.parseParameters(URI.create(factory.getBrokerURL()));
            assertEquals("/tmp/x", options.get(input.startsWith("failover:") ? "jms%2EtrustStore" : "jms.trustSTORE"));
        }
    }

    @Test
    void nativeDecodingDepthAndLastQuestionMarkDecideTheWholeQuery() throws Exception {
        refused("ssl://broker.example:61617?verifyHostName=true&%2576erifyHostName=false", VERIFY_FULL, "verifyHostName=false");
        refused("failover:(" + SSL + "?%2576erifyHostName=false)", VERIFY_FULL, "verifyHostName=false");
        refused("failover:(" + SSL + ")?nested.%76erifyHostName=false", VERIFY_FULL, "verifyHostName=false");
        String literal = "failover:(" + SSL + ")?nested.%2576erifyHostName=false";
        String normal = canonical(literal, literal + "&nested.verifyHostName=true", VERIFY_FULL);
        assertEquals("false", URISupport.parseParameters(effectiveDestinations(normal).getFirst()).get("%76erifyHostName"));
        String discarded = "failover:(" + SSL + ")?nested.verifyHostName=false&x?randomize=false";
        assertEquals(Map.of("randomize", "false"), URISupport.parseComposite(URI.create(discarded)).getParameters());
        canonical(discarded, discarded + "&nested.verifyHostName=true", VERIFY_FULL);
        refused("failover:(" + SSL + ")?x?nested.verifyHostName=false", VERIFY_FULL, "verifyHostName=false");
    }

    @Test
    void delegatedShellQueriesAreDecidedByTheirEffectiveJvmValues() throws Exception {
        String duplicate = SSL + "?verifyHostName=false&verifyHostName=true";
        String reversed = SSL + "?verifyHostName=true&verifyHostName=false";
        String outer = "failover:(" + SSL + ")?nested.verifyHostName=false&nested.verifyHostName=true";
        String encoded = SSL + "?verifyHostName=false&%2576erifyHostName=true";
        String question = SSL + "?verifyHostName=false&x%3FwireFormat.maxInactivityDuration=0";
        assertEquals(Map.of("verifyHostName", "true"), URISupport.parseParameters(URI.create(duplicate)));
        assertEquals(Map.of("verifyHostName", "false"), URISupport.parseParameters(URI.create(reversed)));
        assertEquals(Map.of("nested.verifyHostName", "true"), URISupport.parseComposite(URI.create(outer)).getParameters());
        assertEquals(Map.of("verifyHostName", "true"), URISupport.parseParameters(URI.create(encoded)));
        assertEquals(Map.of("wireFormat.maxInactivityDuration", "0"), URISupport.parseParameters(URI.create(question)));
        canonical(duplicate, duplicate, VERIFY_FULL);
        canonical(outer, outer, VERIFY_FULL);
        canonical(encoded, encoded, VERIFY_FULL);
        canonical(question, question + "&verifyHostName=true", VERIFY_FULL);
        refused(reversed, VERIFY_FULL, "verifyHostName=false");
    }

    @Test
    void untouchedRawOptionsKeepTheirSpelling() throws Exception {
        for (String input : List.of(SSL + "?wireFormat.host=%68ost", SSL + "?jms.clientID=a+b")) {
            canonical(input, input + "&verifyHostName=true", VERIFY_FULL);
        }
    }

    @Test
    void onlyTheRawModeWordsAreAccepted() {
        for (String blank : new String[]{null, "", " "}) {
            assertEquals(DISABLED, HarmonyBrokerTlsMode.of(blank));
        }
        assertEquals(VERIFY_CA, HarmonyBrokerTlsMode.of("verify-ca"));
        assertEquals(VERIFY_FULL, HarmonyBrokerTlsMode.of("verify-full"));
        for (String invalid : List.of("Verify-Full", "bogus")) {
            assertEquals("The message broker TLS mode '" + invalid + "' is not one of disabled, verify-ca, verify-full",
                    assertThrows(IllegalArgumentException.class, () -> HarmonyBrokerTlsMode.of(invalid)).getMessage());
        }
    }

    private static String canonical(String input, String expected, HarmonyBrokerTlsMode mode) throws Exception {
        String result = HarmonyBrokerUrl.normalise(input, mode);
        assertEquals(expected, result);
        assertEquals(result, HarmonyBrokerUrl.normalise(result, mode));
        ActiveMQSslConnectionFactory factory = new ActiveMQSslConnectionFactory();
        factory.setBrokerURL(result);
        HarmonyBrokerUrl.verifyFinalState(factory, input, mode);
        for (String text : List.of(result, factory.getBrokerURL())) {
            for (URI endpoint : effectiveDestinations(text)) {
                assertEquals(mode.hostNameWord(), URISupport.parseParameters(endpoint).get("verifyHostName").toLowerCase());
            }
        }
        return result;
    }

    private static void refused(String input, HarmonyBrokerTlsMode mode, String fragment) {
        String message = assertThrows(IllegalArgumentException.class, () -> HarmonyBrokerUrl.normalise(input, mode)).getMessage();
        assertTrue(message.contains(fragment), message);
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static List<URI> effectiveDestinations(String text) throws Exception {
        URI uri = URI.create(text);
        if (!"failover".equals(uri.getScheme())) {
            return List.of(uri);
        }
        URISupport.CompositeData data = URISupport.parseComposite(uri);
        Map<String, Object> nested = IntrospectionSupport.extractProperties(new HashMap<>(data.getParameters()), "nested.");
        String extra = URISupport.createQueryString(nested);
        List<URI> endpoints = new ArrayList<>(List.of(data.getComponents()));
        if (data.getParameters().containsKey("priorityURIs")) {
            for (String priority : data.getParameters().get("priorityURIs").split(",")) {
                endpoints.add(URI.create(priority));
            }
        }
        List<URI> result = new ArrayList<>();
        for (URI endpoint : endpoints) {
            result.add(URISupport.createURIWithQuery(endpoint,
                    (endpoint.getQuery() == null ? "" : endpoint.getQuery() + "&") + extra));
        }
        return result;
    }

    private static List<Map<String, String>> withoutHostname(List<URI> endpoints) throws Exception {
        List<Map<String, String>> result = new ArrayList<>();
        for (URI endpoint : endpoints) {
            Map<String, String> map = new HashMap<>(URISupport.parseParameters(endpoint));
            map.keySet().removeIf(key -> key.equals("verifyHostName") || key.equals("VerifyHostName") || key.equals("socket.verifyHostName"));
            result.add(map);
        }
        return result;
    }

    private static void initialise(URI uri) throws Exception {
        // Reach the real socket configuration without opening a network connection.
        class SocketProbe extends SslTransport {
            SocketProbe() throws Exception {
                super(null, (SSLSocketFactory) SSLSocketFactory.getDefault(), uri, null, false);
            }
            void check() throws Exception {
                try {
                    Map<String, String> options = new HashMap<>(URISupport.parseParameters(uri));
                    setSocketOptions(IntrospectionSupport.extractProperties(options, "socket."));
                    IntrospectionSupport.setProperties(this, options);
                    initialiseSocket(socket);
                } finally {
                    socket.close();
                }
            }
        }
        new SocketProbe().check();
    }
}
