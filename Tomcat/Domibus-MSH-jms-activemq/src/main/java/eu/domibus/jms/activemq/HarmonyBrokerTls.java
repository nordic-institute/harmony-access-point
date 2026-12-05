package eu.domibus.jms.activemq;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.ActiveMQSslConnectionFactory;
import org.springframework.stereotype.Service;

import java.security.GeneralSecurityException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Trust belongs to this factory alone. Replacing the JVM's default trust would also
 * change every other outbound TLS connection in the process.
 */
@Service
public class HarmonyBrokerTls {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyBrokerTls.class);
    private final DomibusPropertyProvider domibusPropertyProvider;

    public HarmonyBrokerTls(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    public ActiveMQConnectionFactory connectionFactory(String brokerUrl) {
        HarmonyBrokerTlsMode mode = HarmonyBrokerTlsMode.of(domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_MODE));
        String normalised = HarmonyBrokerUrl.normalise(brokerUrl, mode);
        if (!mode.verifies()) {
            ActiveMQConnectionFactory factory = new ActiveMQConnectionFactory();
            factory.setBrokerURL(normalised);
            HarmonyBrokerUrl.verifyFinalState(factory, brokerUrl, mode);
            return factory;
        }
        try {
            String path = domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_CA_FILE);
            HarmonyBrokerTrust trust = path == null || path.isBlank()
                    ? HarmonyBrokerTrust.platform() : HarmonyBrokerTrust.ofFile(path);
            HarmonyBrokerIdentity identity = HarmonyBrokerIdentity.load(domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_KEY_STORE),
                    domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD));
            ActiveMQSslConnectionFactory factory = new ActiveMQSslConnectionFactory();
            factory.setKeyAndTrustManagers(identity.managers(), trust.managers(), null);
            factory.setBrokerURL(normalised);
            HarmonyBrokerUrl.verifyFinalState(factory, brokerUrl, mode);
            LOG.info("Message broker connection under TLS posture '{}', trusting {}{}",
                    mode.word(), trust.description(), identity.description());
            if (!normalised.equals(brokerUrl)) {
                LOG.debug("Normalised message broker URL [{}]", normalised);
            }
            return factory;
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Cannot initialise message broker TLS: " + e.getMessage(), e);
        }
    }

}
