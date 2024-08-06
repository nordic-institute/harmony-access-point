package eu.domibus.tomcat.activemq;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.configuration.api.DomibusConfigurationProvider;
import eu.domibus.configuration.api.DomibusResource;
import eu.domibus.configuration.api.DomibusResourceType;
import eu.domibus.core.spring.DomibusConfigurationProviderManager;
import eu.domibus.core.spring.DomibusResourceUtil;
import eu.domibus.jms.activemq.EmbeddedDomibusBrokerFactoryBean;
import eu.domibus.jms.activemq.DomibusJMSActiveMQConfiguration;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.tomcat.activemq.condition.DummyEmbeddedActiveMQCondition;
import eu.domibus.tomcat.activemq.condition.EmbeddedActiveMQCondition;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.RedeliveryPolicy;
import org.apache.activemq.xbean.BrokerFactoryBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
@Configuration
public class DomibusActiveMQConfiguration {

    private static final DomibusLogger LOGGER = DomibusLoggerFactory.getLogger(DomibusActiveMQConfiguration.class);

    @Value("${activeMQ.embedded.configurationFile}")
    String activeMQConfigurationLocation;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Bean(name = "brokerFactory")
    @Conditional(DummyEmbeddedActiveMQCondition.class)
    public Object dummyActiveMQBroker() {
        LOGGER.debug("Creating a dummy bean to satisfy the depends-on dependencies");
        return new Object();
    }

    @Bean(name = "brokerFactory")
    @Conditional(EmbeddedActiveMQCondition.class)
    public BrokerFactoryBean activeMQBroker() {
        LOGGER.debug("Creating the embedded Active MQ broker from [{}]", activeMQConfigurationLocation);

        DomibusConfigurationProviderManager domibusConfigurationProviderManager = new DomibusConfigurationProviderManager();
        final DomibusConfigurationProvider domibusConfigurationProvider = domibusConfigurationProviderManager.getConfigurationProvider();
        final DomibusResource activeMQFileContentResource = domibusConfigurationProvider.getResource(activeMQConfigurationLocation, DomibusResourceType.DOMIBUS_EMBEDDED_ACTIVEMQ_FILE);
        DomibusResourceUtil domibusResourceUtil = new DomibusResourceUtil();
        final byte[] activeMQFileContent = domibusResourceUtil.domibusResourceToByteArray(activeMQFileContentResource);

        ByteArrayResource byteArrayResource = new ByteArrayResource(activeMQFileContent);

        return new EmbeddedDomibusBrokerFactoryBean(byteArrayResource);
    }

    @Bean(name = DomibusJMSActiveMQConfiguration.MQ_CONNECTION_FACTORY)
    public ActiveMQConnectionFactory activeMQConnectionFactory() {
        ActiveMQConnectionFactory result = new ActiveMQConnectionFactory();

        final String brokerURL = domibusPropertyProvider.getProperty(ACTIVE_MQ_TRANSPORT_CONNECTOR_URI);
        result.setBrokerURL(brokerURL);
        LOGGER.debug("Using ActiveMQ brokerURL [{}]", brokerURL);

        final String userName = domibusPropertyProvider.getProperty(ACTIVE_MQ_USERNAME);
        result.setUserName(userName);
        LOGGER.debug("Using ActiveMQ userName [{}]", userName);

        final String password = domibusPropertyProvider.getProperty(ACTIVE_MQ_PASSWORD); //NOSONAR
        result.setPassword(password);

        final Integer closeTimeout = domibusPropertyProvider.getIntegerProperty(ACTIVE_MQ_CONNECTION_CLOSE_TIMEOUT);
        result.setCloseTimeout(closeTimeout);
        LOGGER.debug("Using ActiveMQ closeTimeout [{}]", closeTimeout);

        final Integer responseTimeout = domibusPropertyProvider.getIntegerProperty(ACTIVE_MQ_CONNECTION_CONNECT_RESPONSE_TIMEOUT);
        result.setConnectResponseTimeout(responseTimeout);
        LOGGER.debug("Using ActiveMQ responseTimeout [{}]", responseTimeout);

        final RedeliveryPolicy defaultRedeliveryPolicy = new RedeliveryPolicy();
        defaultRedeliveryPolicy.setMaximumRedeliveries(0);
        result.getRedeliveryPolicyMap().setDefaultEntry(defaultRedeliveryPolicy);

        return result;
    }
}
