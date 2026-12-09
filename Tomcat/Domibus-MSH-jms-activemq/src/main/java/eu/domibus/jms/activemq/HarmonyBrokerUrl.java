package eu.domibus.jms.activemq;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.ActiveMQSslConnectionFactory;
import org.apache.activemq.util.IntrospectionSupport;
import org.apache.activemq.util.URISupport;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.TreeMap;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * The mode can arrive below the curated channel, so the JVM owns URL normalisation.
 * ActiveMQ reads whole queries, decoding endpoints twice and the failover level once,
 * and discarding everything before the last question mark. Its own parser supplies the
 * effective options and its factory supplies the final state that is verified.
 * The hostname word travels through nested options because failover applies them to
 * every destination it connects, including destinations announced by the broker.
 */
final class HarmonyBrokerUrl {
    private static final String HOST_NAME = "verifyHostName";
    private static final String SOCKET_HOST_NAME = "socket.verifyHostName";
    private static final String TRUST_REASON = "the message broker trust is set through " + ACTIVE_MQ_TLS_CA_FILE;
    private static final String IDENTITY_REASON = "the message broker identity is set through "
            + ACTIVE_MQ_TLS_KEY_STORE + " and " + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD;
    private static final String URL_REASON = "the broker URL is the property itself and no option may replace it";

    private HarmonyBrokerUrl() {
    }

    static String normalise(String url, HarmonyBrokerTlsMode mode) {
        try {
            URI uri = new URI(url);
            validate(uri, mode, false);
            if (!mode.verifies()) {
                return url;
            }
            if (!isFailover(uri)) {
                URI reconciled = reconcileEndpoint(uri);
                return appendCarrier(reconciled.toString(), reconciled.getRawQuery(),
                        URISupport.parseParameters(reconciled), HOST_NAME, mode);
            }

            URISupport.CompositeData data = URISupport.parseComposite(uri);
            Map<String, String> outer = new HashMap<>(data.getParameters());
            boolean rebuildOuter = outer.containsKey("nested." + SOCKET_HOST_NAME);
            outer.remove("nested." + SOCKET_HOST_NAME);
            for (Map.Entry<String, String> option : new ArrayList<>(outer.entrySet())) {
                if (isPriorityUris(option) && option.getValue() != null) {
                    StringJoiner rebuilt = new StringJoiner(",");
                    boolean changed = false;
                    for (URI priority : priorityUris(option.getValue())) {
                        URI reconciled = reconcileEndpoint(priority);
                        rebuilt.add(reconciled.toString());
                        changed |= !priority.equals(reconciled);
                    }
                    String value = rebuilt.toString();
                    if (changed) {
                        outer.put(option.getKey(), value);
                        rebuildOuter = true;
                    }
                }
            }
            StringJoiner components = new StringJoiner(",", uri.getScheme() + ":(", ")");
            for (URI component : data.getComponents()) {
                components.add(reconcileEndpoint(component).toString());
            }
            String ssp = uri.getRawSchemeSpecificPart();
            String tail = "";
            if (URISupport.isCompositeURI(uri)) {
                tail = ssp.substring(URISupport.indexOfParenthesisMatch(ssp, ssp.indexOf('(')) + 1);
            }
            int question = tail.indexOf('?');
            String query = question < 0 ? null : tail.substring(question + 1);
            String path = question < 0 ? tail : tail.substring(0, question);
            if (rebuildOuter) {
                query = encodeFailoverQuery(outer);
            }
            String result = components + path + (query == null ? "" : "?" + query)
                    + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment());
            return appendCarrier(result, query, outer, "nested." + HOST_NAME, mode);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(ACTIVE_MQ_TRANSPORT_CONNECTOR_URI + ": " + e.getMessage(), e);
        }
    }

    static void verifyFinalState(ActiveMQConnectionFactory factory, String given, HarmonyBrokerTlsMode mode) {
        if (factory instanceof ActiveMQSslConnectionFactory ssl) {
            if (ssl.getTrustStore() != null || ssl.getTrustStorePassword() != null
                    || !KeyStore.getDefaultType().equals(ssl.getTrustStoreType())) {
                throw refusal("sets the message broker trust store through a jms. option: " + TRUST_REASON);
            }
            if (ssl.getKeyStore() != null || ssl.getKeyStorePassword() != null
                    || ssl.getKeyStoreKeyPassword() != null
                    || !KeyStore.getDefaultType().equals(ssl.getKeyStoreType())) {
                throw refusal("sets the message broker identity through a jms. option: " + IDENTITY_REASON);
            }
        }
        try {
            URI original = new URI(given);
            URI actual = new URI(factory.getBrokerURL());
            if (!sameDestination(original, actual)) {
                throw refusal("replaces the broker URL through jms.brokerURL: " + URL_REASON);
            }
            if (mode.verifies()) {
                validate(actual, mode, true);
            }
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(ACTIVE_MQ_TRANSPORT_CONNECTOR_URI + ": " + e.getMessage(), e);
        }
    }

    private static void validate(URI uri, HarmonyBrokerTlsMode mode, boolean finalState) throws URISyntaxException {
        if (!isFailover(uri)) {
            Map<String, String> options = URISupport.parseParameters(uri);
            validateReservedOptions(options, mode);
            validateEndpoint(uri, options, mode, finalState);
            return;
        }
        URISupport.CompositeData data = URISupport.parseComposite(uri);
        Map<String, String> outer = data.getParameters();
        validateReservedOptions(outer, mode);
        Map<String, Object> nested = IntrospectionSupport.extractProperties(new HashMap<>(outer), "nested.");
        String extra = URISupport.createQueryString(nested);
        ArrayList<URI> destinations = new ArrayList<>();
        for (URI component : data.getComponents()) {
            destinations.add(component);
        }
        for (Map.Entry<String, String> option : outer.entrySet()) {
            if (isPriorityUris(option) && option.getValue() != null) {
                destinations.addAll(priorityUris(option.getValue()));
            }
        }
        for (URI destination : destinations) {
            validateEndpoint(destination, URISupport.parseParameters(destination), mode, false);
            if (mode.verifies()) {
                String query = (destination.getQuery() == null ? "" : destination.getQuery() + "&") + extra;
                URI applied = URISupport.createURIWithQuery(destination, query);
                validateEndpoint(destination, URISupport.parseParameters(applied), mode, finalState);
            }
        }
    }

    private static void validateEndpoint(URI uri, Map<String, String> options, HarmonyBrokerTlsMode mode, boolean finalState) {
        String scheme = uri.getScheme();
        boolean tls = "ssl".equals(scheme) || "nio+ssl".equals(scheme);
        if (!mode.verifies()) {
            if (tls) {
                throw new IllegalArgumentException("The message broker TLS posture 'disabled' admits no TLS endpoint in "
                        + ACTIVE_MQ_TRANSPORT_CONNECTOR_URI + ", found '" + uri + "'");
            }
            return;
        }
        String posture = "The message broker TLS posture '" + mode.word() + "'";
        if ("tcp".equals(scheme) || "nio".equals(scheme)) {
            throw new IllegalArgumentException(posture + " needs every endpoint of " + ACTIVE_MQ_TRANSPORT_CONNECTOR_URI
                    + " under the ssl or nio+ssl scheme, found '" + uri + "'");
        }
        if (!tls) {
            throw new IllegalArgumentException(posture + " supports a failover list of ssl or nio+ssl endpoints, found the scheme '"
                    + scheme + "'");
        }
        boolean hasCarrier = false;
        for (Map.Entry<String, String> option : options.entrySet()) {
            boolean direct = "VerifyHostName".equals(fold(option.getKey()));
            boolean socket = SOCKET_HOST_NAME.equals(option.getKey());
            if (direct || socket) {
                if (!mode.hostNameWord().equalsIgnoreCase(option.getValue()) || (finalState && socket)) {
                    throw new IllegalArgumentException(posture + " reserves the host name check, found '"
                            + option.getKey() + "=" + option.getValue() + "' on '" + uri + "' in "
                            + ACTIVE_MQ_TRANSPORT_CONNECTOR_URI);
                }
                hasCarrier |= direct;
            }
        }
        if (finalState && !hasCarrier) {
            throw new IllegalArgumentException(posture + " reserves the host name check, found 'verifyHostName=null' on '"
                    + uri + "' in " + ACTIVE_MQ_TRANSPORT_CONNECTOR_URI);
        }
        if (options.containsKey("updateURIsURL")) {
            throw reservedOption("updateURIsURL", destinationsReason(mode));
        }
    }

    private static void validateReservedOptions(Map<String, String> options, HarmonyBrokerTlsMode mode) {
        for (String name : options.keySet()) {
            if (mode.verifies() && "UpdateURIsURL".equals(fold(name))) {
                throw reservedOption(name, destinationsReason(mode));
            }
            if (!name.startsWith("jms.")) {
                continue;
            }
            String property = fold(name.substring(4));
            if ("BrokerURL".equals(property)) {
                throw reservedOption(name, URL_REASON);
            }
            if (mode.verifies()) {
                switch (property) {
                    case "TrustStore", "TrustStorePassword", "TrustStoreType" -> throw reservedOption(name, TRUST_REASON);
                    case "KeyStore", "KeyStorePassword", "KeyStoreType", "KeyStoreKeyPassword" -> throw reservedOption(name, IDENTITY_REASON);
                    default -> { }
                }
            }
        }
    }

    private static String destinationsReason(HarmonyBrokerTlsMode mode) {
        return "the destinations under the message broker TLS posture '" + mode.word()
                + "' are the configured hosts and the broker's own announcements, never an external list";
    }

    private static IllegalArgumentException reservedOption(String name, String reason) {
        return refusal("carries '" + name + "': " + reason);
    }

    private static IllegalArgumentException refusal(String explanation) {
        return new IllegalArgumentException(ACTIVE_MQ_TRANSPORT_CONNECTOR_URI + " " + explanation
                + ", remove the option from the URL.");
    }

    private static String fold(String name) {
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static boolean isFailover(URI uri) {
        return "failover".equals(uri.getScheme());
    }

    private static boolean isPriorityUris(Map.Entry<String, String> option) {
        return "PriorityURIs".equals(fold(option.getKey()));
    }

    private static ArrayList<URI> priorityUris(String value) throws URISyntaxException {
        ArrayList<URI> result = new ArrayList<>();
        for (String entry : value.split(",")) {
            result.add(new URI(entry.trim()));
        }
        return result;
    }

    private static URI reconcileEndpoint(URI uri) throws URISyntaxException {
        Map<String, String> options = new HashMap<>(URISupport.parseParameters(uri));
        if (!options.containsKey(SOCKET_HOST_NAME)) {
            return uri;
        }
        options.remove(SOCKET_HOST_NAME);
        String text = uri.toString();
        int question = text.indexOf('?');
        String query = encodeEndpointQuery(options);
        return new URI(text.substring(0, question) + (query.isEmpty() ? "" : "?" + query)
                + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment()));
    }

    private static String encodeEndpointQuery(Map<String, String> options) {
        StringJoiner query = new StringJoiner("&");
        for (Map.Entry<String, String> option : new TreeMap<>(options).entrySet()) {
            if (option.getValue() == null) {
                query.add(encode(option.getKey()).replace("+", "%20"));
            } else {
                String name = encode(option.getKey());
                String value = encode(option.getValue());
                query.add(encode(name) + "=" + encode(value));
            }
        }
        return query.toString();
    }

    private static String encodeFailoverQuery(Map<String, String> options) {
        StringJoiner query = new StringJoiner("&");
        for (Map.Entry<String, String> option : new TreeMap<>(options).entrySet()) {
            if (option.getValue() == null) {
                query.add(option.getKey());
            } else {
                query.add(encode(option.getKey()) + "=" + encode(option.getValue()));
            }
        }
        return query.toString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String appendCarrier(String text, String query, Map<String, String> options,
                                        String name, HarmonyBrokerTlsMode mode) {
        if (mode.hostNameWord().equalsIgnoreCase(options.get(name))) {
            return text;
        }
        int fragment = text.indexOf('#');
        String end = fragment < 0 ? "" : text.substring(fragment);
        String start = fragment < 0 ? text : text.substring(0, fragment);
        return start + (query == null ? "?" : query.isEmpty() ? "" : "&") + name + "=" + mode.hostNameWord() + end;
    }

    private static boolean sameDestination(URI given, URI actual) throws URISyntaxException {
        if (!Objects.equals(given.getScheme(), actual.getScheme())
                || !Objects.equals(given.getAuthority(), actual.getAuthority())
                || !Objects.equals(given.getPath(), actual.getPath())) {
            return false;
        }
        if (!isFailover(given)) {
            return true;
        }
        URISupport.CompositeData before = URISupport.parseComposite(given);
        URISupport.CompositeData after = URISupport.parseComposite(actual);
        if (!Objects.equals(before.getPath(), after.getPath())
                || before.getComponents().length != after.getComponents().length) {
            return false;
        }
        for (int i = 0; i < before.getComponents().length; i++) {
            if (!sameDestination(before.getComponents()[i], after.getComponents()[i])) {
                return false;
            }
        }
        return true;
    }
}
