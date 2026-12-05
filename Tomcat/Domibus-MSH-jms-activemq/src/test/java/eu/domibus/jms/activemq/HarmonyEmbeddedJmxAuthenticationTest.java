package eu.domibus.jms.activemq;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import javax.management.remote.JMXAuthenticator;
import javax.management.remote.JMXPrincipal;
import javax.security.auth.Subject;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyEmbeddedJmxAuthenticationTest {
    private static final String ACCOUNT = "jmx-operator";
    private static final String PASSWORD = "jmx-test-password";
    private static final String ALL_SPACE_PASSWORD = "   ";

    private ListAppender<ILoggingEvent> emittedLog;

    @BeforeEach
    void captureTheComponentLog() {
        emittedLog = new ListAppender<>();
        emittedLog.start();
        logger().addAppender(emittedLog);
    }

    @AfterEach
    void releaseTheComponentLog() {
        logger().detachAppender(emittedLog);
        emittedLog.stop();
    }

    @Test
    void anAllSpacePasswordIsAValueTheAuthenticatorAcceptsExactly() {
        JMXAuthenticator authenticator = new HarmonyEmbeddedJmxAuthentication(ACCOUNT, ALL_SPACE_PASSWORD);
        assertPrincipal(authenticator.authenticate(new String[]{ACCOUNT, ALL_SPACE_PASSWORD}));
        assertThrows(SecurityException.class, () -> authenticator.authenticate(new String[]{ACCOUNT, ""}));
        assertThrows(SecurityException.class, () -> authenticator.authenticate(new String[]{ACCOUNT, "  "}));
    }

    @Test
    void theResolvedPairAuthenticatesAMatchingArray() {
        assertPrincipal(new HarmonyEmbeddedJmxAuthentication(ACCOUNT, PASSWORD).authenticate(new String[]{ACCOUNT, PASSWORD}));
    }

    @Test
    void everyOtherCredentialIsRefusedWithoutDisclosingThePassword() {
        JMXAuthenticator authenticator = new HarmonyEmbeddedJmxAuthentication(ACCOUNT, PASSWORD);
        for (Object credentials : List.of(
                new String[]{ACCOUNT, "not-the-password"},
                new String[]{"not-the-account", PASSWORD},
                "jmx-operator:jmx-test-password",
                new String[]{ACCOUNT},
                new String[]{ACCOUNT, PASSWORD, "extra"})) {
            String message = assertThrows(SecurityException.class, () -> authenticator.authenticate(credentials)).getMessage();
            assertEquals("Authentication failed", message);
            assertFalse(message.contains(PASSWORD));
        }
        assertEquals("Authentication failed",
                assertThrows(SecurityException.class, () -> authenticator.authenticate(null)).getMessage());
        assertTrue(emittedLog.list.stream().noneMatch(event -> event.getFormattedMessage().contains(PASSWORD)));
    }

    private static void assertPrincipal(Subject subject) {
        assertTrue(subject.isReadOnly());
        assertEquals(1, subject.getPrincipals().size());
        assertEquals(new JMXPrincipal(ACCOUNT), subject.getPrincipals().iterator().next());
    }

    private static Logger logger() {
        return (Logger) LoggerFactory.getLogger(HarmonyEmbeddedJmxAuthentication.class);
    }
}
