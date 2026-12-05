package eu.domibus.jms.activemq;

import javax.management.remote.JMXAuthenticator;
import javax.management.remote.JMXPrincipal;
import javax.security.auth.Subject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * The account the embedded broker's JMX connector checks when Harmony installs the
 * authentication of that channel.
 *
 * <p>That connector serves the whole platform MBeanServer to whoever reaches its port, so the
 * account is the only thing between a peer on the network and every MBean. The embedded broker
 * builds this authenticator from the account it settled for the start, the configured pair or
 * a generated one, and installs it in the management context before the connector exists.
 *
 * <p>A password made of spaces is a value: the provider hands it over unchanged and the client
 * presents it unchanged, so refusing it would make one shape of the operator's secret silently
 * unusable.
 */
final class HarmonyEmbeddedJmxAuthentication implements JMXAuthenticator {

    private final String username;

    private final byte[] usernameBytes;

    private final byte[] passwordBytes;

    HarmonyEmbeddedJmxAuthentication(String username, String password) {
        this.username = username;
        this.usernameBytes = username.getBytes(StandardCharsets.UTF_8);
        this.passwordBytes = password.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Both halves are compared in constant time and both are always compared, so the answer's
     * timing tells a caller nothing about which half was wrong.
     */
    @Override
    public Subject authenticate(Object credentials) {
        if (credentials instanceof String[] pair && pair.length == 2) {
            boolean usernameMatches = matches(pair[0], usernameBytes);
            boolean passwordMatches = matches(pair[1], passwordBytes);
            if (usernameMatches & passwordMatches) {
                return new Subject(true, Set.of(new JMXPrincipal(username)), Set.of(), Set.of());
            }
        }
        throw new SecurityException("Authentication failed");
    }

    private static boolean matches(String presented, byte[] expected) {
        return presented != null && MessageDigest.isEqual(presented.getBytes(StandardCharsets.UTF_8), expected);
    }
}
