package eu.domibus.jms.activemq;

import eu.domibus.api.property.DomibusPropertyProvider;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_AUTHENTICATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_USER;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_USERNAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(JMockitExtension.class)
class HarmonyBrokerAccountsTest {
    private static final String JMS_USER = "ap-client";
    private static final String ALL_SPACE_PASSWORD = "   ";
    private static final String REFUSAL = "The message broker JMX account is incomplete: set both HARMONY_BROKER_JMX_USER and HARMONY_BROKER_JMX_PASSWORD, or neither.";

    @Injectable
    DomibusPropertyProvider properties;

    @Test
    void theConfiguredJmsAccountIsReturnedAsRead() {
        configure("the operator's own broker password", null, null, JmxBrokerState.EMBEDDED_UNAUTHENTICATED);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(properties);
        assertEquals(JMS_USER, accounts.jmsUsername());
        assertEquals("the operator's own broker password", accounts.jmsPassword());
    }

    @Test
    void anAllSpaceJmsPasswordIsAValue() {
        configure(ALL_SPACE_PASSWORD, null, null, JmxBrokerState.EMBEDDED_UNAUTHENTICATED);
        assertEquals(ALL_SPACE_PASSWORD, new HarmonyBrokerAccounts(properties).jmsPassword());
    }

    @Test
    void anExternalBrokerKeepsWhateverIsConfigured() {
        new Expectations() {{
            properties.getProperty(ACTIVE_MQ_USERNAME); result = JMS_USER;
            properties.getProperty(ACTIVE_MQ_PASSWORD); returns(null, "");
            properties.getProperty(ACTIVE_MQ_JMX_USER); result = null;
            properties.getProperty(ACTIVE_MQ_JMX_PASSWORD); result = null;
            properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); minTimes = 0;
            result = JmxBrokerState.EXTERNAL.authentication();
        }};
        assertNull(new HarmonyBrokerAccounts(properties).jmsPassword());
        assertEquals("", new HarmonyBrokerAccounts(properties).jmsPassword());
    }

    @Test
    void aCompletePairIsKeptWithAnAllSpacePasswordAndTheFlagIsNeverRead() {
        configure("", "account", ALL_SPACE_PASSWORD, JmxBrokerState.EXTERNAL);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(properties);
        assertEquals("account", accounts.jmxAccount().username());
        assertEquals(ALL_SPACE_PASSWORD, accounts.jmxAccount().password());
        new Verifications() {{
            properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); times = 0;
        }};
    }

    @Test
    void aBlankAccountBesideAPasswordIsRefused() {
        configure("", " ", "password", JmxBrokerState.EMBEDDED_AUTHENTICATED);
        assertEquals(REFUSAL, assertThrows(IllegalStateException.class, () -> new HarmonyBrokerAccounts(properties)).getMessage());
    }

    @Test
    void anAccountBesideANullPasswordIsRefused() {
        configure("", "account", null, JmxBrokerState.EMBEDDED_AUTHENTICATED);
        assertEquals(REFUSAL, assertThrows(IllegalStateException.class, () -> new HarmonyBrokerAccounts(properties)).getMessage());
    }

    @Test
    void anAccountBesideAnEmptyPasswordIsRefused() {
        configure("", "account", "", JmxBrokerState.EMBEDDED_AUTHENTICATED);
        assertEquals(REFUSAL, assertThrows(IllegalStateException.class, () -> new HarmonyBrokerAccounts(properties)).getMessage());
    }

    /**
     * No source carries the authentication key beside an external broker, so constructing the
     * accounts and reading both configured accounts must not touch it.
     */
    @Test
    void anExternalBrokerDoesNotGenerateAndNeverReadsTheAuthenticationKey() {
        configure(null, null, null, JmxBrokerState.EXTERNAL);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(properties);
        assertEquals(JMS_USER, accounts.jmsUsername());
        assertNull(accounts.jmsPassword());
        assertNull(accounts.jmxAccount());
        new Verifications() {{
            properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); times = 0;
        }};
    }

    @Test
    void theFlagIsResolvedOnceOnRequest() {
        configure("", null, null, JmxBrokerState.EMBEDDED_AUTHENTICATED);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(properties);
        assertTrue(accounts.jmxAuthenticationEnabled());
        assertTrue(accounts.jmxAuthenticationEnabled());
        new Verifications() {{
            properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); times = 1;
        }};
    }

    @Test
    void theProvidersOwnExceptionPropagatesWhenNoSourceCarriesTheFlag() {
        configure("", null, null, JmxBrokerState.EXTERNAL);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(properties);
        String message = assertThrows(IllegalStateException.class, accounts::jmxAuthenticationEnabled).getMessage();
        assertEquals(((Exception) JmxBrokerState.EXTERNAL.authentication()).getMessage(), message);
    }

    @Test
    void aGeneratedPasswordHasThirtyTwoPrintableCharacters() {
        configure("", null, null, JmxBrokerState.EMBEDDED_AUTHENTICATED);
        String generated = new HarmonyBrokerAccounts(properties).generatePassword();
        assertEquals(32, generated.length());
        assertTrue(generated.chars().allMatch(character -> character >= 32 && character <= 126),
                "every printable character is allowed and nothing else is generated: [" + generated + "]");
    }

    private void configure(String jmsPassword, String jmxUsername, String jmxPassword, JmxBrokerState broker) {
        new Expectations() {{
            properties.getProperty(ACTIVE_MQ_USERNAME); result = JMS_USER;
            properties.getProperty(ACTIVE_MQ_PASSWORD); result = jmsPassword;
            properties.getProperty(ACTIVE_MQ_JMX_USER); result = jmxUsername;
            properties.getProperty(ACTIVE_MQ_JMX_PASSWORD); result = jmxPassword;
            properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); minTimes = 0;
            result = broker.authentication();
        }};
    }
}
