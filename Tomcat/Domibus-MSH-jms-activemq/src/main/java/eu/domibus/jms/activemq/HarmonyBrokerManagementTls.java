package eu.domibus.jms.activemq;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import javax.management.remote.JMXConnector;
import javax.management.remote.JMXServiceURL;
import javax.net.ssl.SSLContext;
import javax.rmi.ssl.SslRMIClientSocketFactory;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.security.GeneralSecurityException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * The TLS posture of the management channel (JMX) to an external message broker.
 *
 * <p>The JDK's RMI client reads its identity from the JVM's default SSL context and nowhere
 * else, so installing that context is what puts the client certificate on the invocation leg.
 * The same context serves every other TLS client of the process that relies on the default,
 * which therefore trusts the management CA as well, the operating condition the operator guides state.
 *
 * <p>The RMI client socket factory caches the default context at the first socket it opens
 * and never reads it again. The installation therefore runs before any JMX consumer exists,
 * as a constructor dependency of both, and rotating the identity is a restart of the JVM.
 *
 * <p>The stub check flag is a String because the RMI connector casts it.
 */
@Service
public class HarmonyBrokerManagementTls {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyBrokerManagementTls.class);

    private static final String REGISTRY_SOCKET_FACTORY = "com.sun.jndi.rmi.factory.socket";
    private static final String CHECK_STUB = "jmx.remote.x.check.stub";
    private static final String MODE_DISABLED = "disabled";
    private static final String MODE_MUTUAL = "mutual";
    private static final String MODE_VERIFY_FULL = "verify-full";
    private static final String JNDI_PATH_PREFIX = "/jndi/";
    private static final String AGENT_REGISTRY_NAME = "/jmxrmi";
    private static final int SUPPORTED_FEATURE = 21;
    private static final Runtime.Version FIRST_SUPPORTED_RUNTIME = Runtime.Version.parse("21.0.10");
    private static final String NEEDS = "The message broker management channel under TLS needs ";

    private final DomibusPropertyProvider domibusPropertyProvider;

    private SslRMIClientSocketFactory socketFactory;

    public HarmonyBrokerManagementTls(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @PostConstruct
    public void initialise() {
        String mode = domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_TLS_MODE);
        if (!tlsConfigured(mode)) {
            return;
        }
        requireSupportedRuntime(Runtime.version());
        if (StringUtils.isBlank(domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_USER))) {
            throw new IllegalArgumentException(NEEDS + "an account in " + ACTIVE_MQ_JMX_USER);
        }
        String password = domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_PASSWORD);
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException(NEEDS + "a nonempty " + ACTIVE_MQ_JMX_PASSWORD);
        }
        requireAgentUrls(domibusPropertyProvider.getCommaSeparatedPropertyValues(ACTIVE_MQ_JMXURL));
        try {
            boolean mutualMode = MODE_MUTUAL.equals(mode);
            HarmonyBrokerIdentity identity = mutualMode ? HarmonyBrokerIdentity.load(
                    domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_KEY_STORE),
                    domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD)) : HarmonyBrokerIdentity.none();
            if (mutualMode && !identity.present()) {
                throw new IllegalArgumentException(NEEDS + "the client identity in " + ACTIVE_MQ_TLS_KEY_STORE
                        + " and " + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);
            }
            String caFile = domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_TLS_CA_FILE);
            HarmonyBrokerTrust trust = StringUtils.isBlank(caFile)
                    ? HarmonyBrokerTrust.platform() : HarmonyBrokerTrust.platformWith(caFile);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(identity.managers(), trust.managers(), null);
            SSLContext.setDefault(context);
            socketFactory = new SslRMIClientSocketFactory();
            LOG.info("Message broker management channel under {} TLS on runtime '{}', trusting {}{}",
                    mode, Runtime.version(), trust.description(), identity.description());
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Cannot initialise the message broker management channel TLS: " + e.getMessage(), e);
        }
    }

    public Map<String, Object> environment(String username, String password) {
        if (StringUtils.isBlank(username) || password == null || password.isEmpty()) {
            LOG.debug("Using JMX without authentication");
            return null;
        }
        LOG.debug("Using JMX authentication with username [{}]", username);
        Map<String, Object> environment = new HashMap<>();
        environment.put(JMXConnector.CREDENTIALS, new String[]{username, password});
        if (socketFactory != null) {
            environment.put(REGISTRY_SOCKET_FACTORY, socketFactory);
            environment.put(CHECK_STUB, "true");
        }
        return environment;
    }

    private static boolean tlsConfigured(String property) {
        if (property == null || property.isBlank() || MODE_DISABLED.equals(property)) {
            return false;
        }
        if (MODE_MUTUAL.equals(property) || MODE_VERIFY_FULL.equals(property)) {
            return true;
        }
        throw new IllegalArgumentException("The message broker management TLS mode '" + property
                + "' is not one of " + MODE_DISABLED + ", " + MODE_MUTUAL + ", " + MODE_VERIFY_FULL);
    }

    static void requireSupportedRuntime(Runtime.Version version) {
        if (version.feature() != SUPPORTED_FEATURE || version.pre().isPresent()
                || version.compareToIgnoreOptional(FIRST_SUPPORTED_RUNTIME) < 0) {
            throw new IllegalArgumentException(NEEDS + "a Java " + SUPPORTED_FEATURE + " runtime at " + FIRST_SUPPORTED_RUNTIME
                    + " or later, whose RMI client verifies the broker's host name, found '" + version + "'");
        }
    }

    /**
     * An entry may carry credentials, so the refusal names its position and chains no parser
     * exception, whose message would carry the text.
     */
    private static void requireAgentUrls(List<String> entries) {
        for (int index = 0; index < entries.size(); index++) {
            if (!agentUrl(entries.get(index))) {
                throw new IllegalArgumentException(NEEDS + "every " + ACTIVE_MQ_JMXURL
                        + " entry of the form service:jmx:rmi:///jndi/rmi://host[:port]/jmxrmi, entry "
                        + (index + 1) + " of " + entries.size() + " is not");
            }
        }
    }

    private static boolean agentUrl(String entry) {
        try {
            JMXServiceURL url = new JMXServiceURL(entry);
            if (!"rmi".equals(url.getProtocol()) || !url.getURLPath().startsWith(JNDI_PATH_PREFIX)) {
                return false;
            }
            URI registry = new URI(url.getURLPath().substring(JNDI_PATH_PREFIX.length()));
            return "rmi".equals(registry.getScheme()) && registry.getHost() != null
                    && registry.getUserInfo() == null && registry.getQuery() == null && registry.getFragment() == null
                    && AGENT_REGISTRY_NAME.equals(registry.getPath());
        } catch (MalformedURLException | URISyntaxException e) {
            return false;
        }
    }
}
