package eu.domibus.jms.activemq;

import eu.domibus.api.property.DomibusPropertyProvider;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_AUTHENTICATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_USER;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_USERNAME;

/**
 * The message broker accounts the operator configured, read once when the context builds them.
 *
 * <p>Each account is kept as it was configured. A password made of spaces is a value, and an
 * absent password stays absent, which is what the clients of an external broker present. The
 * JMX pair is complete or absent, never half. Nothing here knows which broker runs, and nothing
 * is generated on this class's own account: a broker that installs an authentication without a
 * configured secret asks for one.
 *
 * <p>The JMX authentication flag carries a value only beside the embedded broker, which is why
 * no constructor reads it. It is resolved on the first request, and the only requester is the
 * embedded broker composing the JMX channel it was given.
 */
@Service("harmonyBrokerAccounts")
public class HarmonyBrokerAccounts {

    private static final int PASSWORD_LENGTH = 32;

    /** The printable ASCII range a generated password draws from, upper bound exclusive. */
    private static final int FIRST_PRINTABLE = 32;
    private static final int BEYOND_LAST_PRINTABLE = 127;

    private final DomibusPropertyProvider properties;
    private final SecureRandom random = new SecureRandom();
    private final String jmsUsername;
    private final String jmsPassword;
    private final JmxAccount jmxAccount;
    private Boolean jmxAuthenticationEnabled;

    public HarmonyBrokerAccounts(DomibusPropertyProvider properties) {
        this.properties = properties;
        this.jmsUsername = properties.getProperty(ACTIVE_MQ_USERNAME);
        this.jmsPassword = properties.getProperty(ACTIVE_MQ_PASSWORD);
        this.jmxAccount = configuredJmxAccount(properties.getProperty(ACTIVE_MQ_JMX_USER), properties.getProperty(ACTIVE_MQ_JMX_PASSWORD));
    }

    private static JmxAccount configuredJmxAccount(String username, String password) {
        boolean hasUsername = StringUtils.isNotBlank(username);
        boolean hasPassword = StringUtils.isNotEmpty(password);
        if (hasUsername != hasPassword) {
            throw new IllegalStateException("The message broker JMX account is incomplete: set both HARMONY_BROKER_JMX_USER and HARMONY_BROKER_JMX_PASSWORD, or neither.");
        }
        return hasUsername ? new JmxAccount(username, password) : null;
    }

    String jmsUsername() {
        return jmsUsername;
    }

    /** The configured value as read, null or empty when none is configured. */
    String jmsPassword() {
        return jmsPassword;
    }

    /** The configured pair, null when none is configured. */
    JmxAccount jmxAccount() {
        return jmxAccount;
    }

    /**
     * Resolved once, at the first request. The provider's own exception propagates when no
     * source carries the key.
     */
    synchronized boolean jmxAuthenticationEnabled() {
        if (jmxAuthenticationEnabled == null) {
            jmxAuthenticationEnabled = Boolean.TRUE.equals(properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION));
        }
        return jmxAuthenticationEnabled;
    }

    String generatePassword() {
        return random.ints(PASSWORD_LENGTH, FIRST_PRINTABLE, BEYOND_LAST_PRINTABLE)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    /** A JMX account. It has no text representation, so the password never reaches a log line. */
    static final class JmxAccount {
        private final String username;
        private final String password;

        JmxAccount(String username, String password) {
            this.username = username;
            this.password = password;
        }

        String username() {
            return username;
        }

        String password() {
            return password;
        }
    }
}
