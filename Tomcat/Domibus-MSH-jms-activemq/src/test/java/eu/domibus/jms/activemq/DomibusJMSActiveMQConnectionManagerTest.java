package eu.domibus.jms.activemq;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyProvenance;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.apache.activemq.broker.jmx.BrokerViewMBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import javax.management.MBeanServerConnection;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(JMockitExtension.class)
class DomibusJMSActiveMQConnectionManagerTest {
    private static final String SERVICE_URL = "service:jmx:rmi:///jndi/rmi://localhost:1199/jmxrmi";
    private static final String BROKER_NAME = "localhost";
    private static final String ACCOUNT = "someone";
    private static final String ALL_SPACE_PASSWORD = "   ";

    @Injectable
    HarmonyPropertyProvenance provenance;
    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;
    @Injectable
    ObjectProvider<MBeanServerConnection> mBeanServerConnections;
    @Injectable
    ObjectProvider<BrokerViewMBean> mBeanProxyFactoryBeans;
    @Injectable
    ObjectProvider<DomibusJMSActiveMQBroker> domibusJMSActiveMQBrokers;
    @Injectable
    HarmonyBrokerManagementTls harmonyBrokerManagementTls;

    @Test
    void anExplicitUrlPresentsTheConfiguredPairIncludingSpaces() throws Exception {
        configured(false, JmxBrokerState.EMBEDDED_AUTHENTICATED, ACCOUNT, ALL_SPACE_PASSWORD);
        manager(JmxBrokerState.EMBEDDED_AUTHENTICATED).init();
        presented(ACCOUNT, ALL_SPACE_PASSWORD);
    }

    @Test
    void aDerivedUrlPresentsTheSharedGeneratedPair() throws Exception {
        configured(true, JmxBrokerState.EMBEDDED_AUTHENTICATED, null, null);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(domibusPropertyProvider);
        HarmonyEmbeddedBrokerService product = (HarmonyEmbeddedBrokerService) JmxBrokerState.EMBEDDED_AUTHENTICATED.product(accounts);
        manager(product, accounts).init();
        assertNotNull(product.installedJmxAccount());
        presented(product.installedJmxAccount().username(), product.installedJmxAccount().password());
    }

    @Test
    void anExplicitUrlWithIdenticalTextNeverGetsTheGeneratedPairAndWarns() throws Exception {
        configured(false, JmxBrokerState.EMBEDDED_AUTHENTICATED, null, null);
        Logger logger = (Logger) LoggerFactory.getLogger(HarmonyBrokerClientAccounts.class);
        ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        logger.addAppender(log);
        try {
            HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(domibusPropertyProvider);
            HarmonyEmbeddedBrokerService product = (HarmonyEmbeddedBrokerService) JmxBrokerState.EMBEDDED_AUTHENTICATED.product(accounts);
            manager(product, accounts).init();
            assertNotNull(product.installedJmxAccount());
            presented(null, null);
            assertEquals(List.of("JMX authentication is on for the embedded broker and no account is set: the monitoring client presents no credentials to the explicit JMX URL"),
                    log.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList());
            assertTrue(log.list.stream().noneMatch(event -> event.getFormattedMessage().contains(product.installedJmxAccount().password())));
        } finally {
            logger.detachAppender(log);
            log.stop();
        }
    }

    @Test
    void anEmbeddedBrokerWithAuthenticationOffGeneratesAndPresentsNothing() throws Exception {
        configured(true, JmxBrokerState.EMBEDDED_UNAUTHENTICATED, null, null);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(domibusPropertyProvider);
        HarmonyEmbeddedBrokerService product = (HarmonyEmbeddedBrokerService) JmxBrokerState.EMBEDDED_UNAUTHENTICATED.product(accounts);
        manager(product, accounts).init();
        assertNull(product.installedJmxAccount());
        presented(null, null);
    }

    /**
     * Beside an external broker no source carries the authentication key, so either URL form must
     * start without reading it.
     */
    @Test
    void aDerivedUrlForAnExternalBrokerDoesNotGenerateCredentials() throws Exception {
        configured(true, JmxBrokerState.EXTERNAL, null, null);
        manager(JmxBrokerState.EXTERNAL).init();
        presented(null, null);
    }

    @Test
    void anExplicitUrlForAnExternalBrokerWithoutAnAccountPresentsNoCredentials() throws Exception {
        configured(false, JmxBrokerState.EXTERNAL, null, null);
        manager(JmxBrokerState.EXTERNAL).init();
        presented(null, null);
    }

    private DomibusJMSActiveMQConnectionManager manager(JmxBrokerState state) throws Exception {
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(domibusPropertyProvider);
        return manager(state.product(accounts), accounts);
    }

    private DomibusJMSActiveMQConnectionManager manager(Object product, HarmonyBrokerAccounts accounts) {
        HarmonyBrokerClientAccounts clientAccounts = new HarmonyBrokerClientAccounts(product, accounts, provenance);
        return new DomibusJMSActiveMQConnectionManager(domibusPropertyProvider, mBeanServerConnections,
                mBeanProxyFactoryBeans, domibusJMSActiveMQBrokers, harmonyBrokerManagementTls, clientAccounts);
    }

    private void presented(String username, String password) {
        new Verifications() {{
            domibusJMSActiveMQBrokers.getObject(BROKER_NAME, SERVICE_URL, username, password, mBeanServerConnections, mBeanProxyFactoryBeans); times = 1;
            provenance.isDerived(ACTIVE_MQ_JMXURL); times = 1;
        }};
    }

    private void configured(boolean derived, JmxBrokerState broker, String username, String password) {
        new Expectations() {{
            domibusPropertyProvider.getCommaSeparatedPropertyValues(ACTIVE_MQ_JMXURL);
            result = List.of(SERVICE_URL);
            domibusPropertyProvider.getCommaSeparatedPropertyValues(ACTIVE_MQ_BROKER_NAME);
            result = List.of(BROKER_NAME);
            domibusPropertyProvider.getProperty(ACTIVE_MQ_USERNAME);
            result = "ap-client";
            domibusPropertyProvider.getProperty(ACTIVE_MQ_PASSWORD);
            result = "configured-broker-secret";
            domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_USER);
            result = username;
            domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_PASSWORD);
            result = password;
            domibusPropertyProvider.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); minTimes = 0;
            result = broker.authentication();
            provenance.isDerived(ACTIVE_MQ_JMXURL); result = derived;
        }};
    }
}
