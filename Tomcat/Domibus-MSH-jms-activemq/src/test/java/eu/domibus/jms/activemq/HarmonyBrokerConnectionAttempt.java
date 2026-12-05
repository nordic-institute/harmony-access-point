package eu.domibus.jms.activemq;

import jakarta.jms.Connection;
import jakarta.jms.JMSException;
import org.apache.activemq.ActiveMQConnectionFactory;

final class HarmonyBrokerConnectionAttempt {
    private HarmonyBrokerConnectionAttempt() {
    }

    static boolean accepted(ActiveMQConnectionFactory factory) {
        try (Connection connection = factory.createConnection()) {
            connection.start();
            return true;
        } catch (JMSException refused) {
            return false;
        }
    }

    static boolean accepted(String brokerUrl, String username, String password) {
        ActiveMQConnectionFactory factory = new ActiveMQConnectionFactory(brokerUrl);
        if (username != null) {
            factory.setUserName(username);
            factory.setPassword(password);
        }
        return accepted(factory);
    }
}
