package eu.domibus.jms.activemq;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyProvenance;
import jakarta.jms.Connection;
import jakarta.jms.Session;
import mockit.Expectations;
import mockit.Injectable;
import mockit.integration.junit5.JMockitExtension;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.broker.BrokerPlugin;
import org.apache.activemq.broker.BrokerRegistry;
import org.apache.activemq.broker.BrokerService;
import org.apache.activemq.security.SimpleAuthenticationPlugin;
import org.apache.activemq.xbean.XBeanBrokerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jms.connection.SingleConnectionFactory;

import javax.management.remote.JMXConnectorServer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_AUTHENTICATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_USER;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_USERNAME;
import static eu.domibus.jms.activemq.HarmonyBrokerConnectionAttempt.accepted;
import static eu.domibus.jms.spi.InternalJMSConstants.PROP_MAX_BROWSE_SIZE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(JMockitExtension.class)
class HarmonyEmbeddedBrokerLifecycleTest {
    private static final String BROKER_NAME_PROPERTY = "harmony.test.broker.name";
    private static final String JMS_USER = "ap-client";
    private static final String CONFIGURED_PASSWORD = "configured-broker-secret";
    private static final String NOTICE = "Harmony installs no authentication on the selected message broker and the Access Point clients present the configured credentials.";
    private static final AtomicInteger CASES = new AtomicInteger();

    @Injectable
    DomibusPropertyProvider properties;
    private String brokerName;
    private AnnotationConfigApplicationContext parent;
    private ListAppender<ILoggingEvent> noticeLog;

    @BeforeEach
    void nameTheBrokerAndCaptureTheNotices() {
        brokerName = "harmony-lifecycle-case-" + CASES.incrementAndGet();
        System.setProperty(BROKER_NAME_PROPERTY, brokerName);
        noticeLog = new ListAppender<>();
        noticeLog.start();
        noticeLogger().addAppender(noticeLog);
    }

    @AfterEach
    void closeTheContextAndReleaseTheLog() {
        if (parent != null) {
            parent.close();
        }
        System.clearProperty(BROKER_NAME_PROPERTY);
        noticeLogger().detachAppender(noticeLog);
        noticeLog.stop();
    }

    @Test
    void theNativeStartSelectsTheHarmonyTypeAndTheClientIsAcceptedWithTheViewsPassword() {
        configure(CONFIGURED_PASSWORD, false);
        parent = parentWithClients("harmony-broker-managed.xml");
        parent.refresh();

        HarmonyEmbeddedBrokerService product = assertInstanceOf(HarmonyEmbeddedBrokerService.class, parent.getBean("brokerFactory"));
        assertTrue(product.isStarted());
        assertEquals(product.installedJmsPassword(), parent.getBean(HarmonyBrokerClientAccounts.class).jmsPassword());
        assertTrue(accepted(parent.getBean(ActiveMQConnectionFactory.class)));
        assertFalse(accepted(vmUrl(), JMS_USER, "not the installed password"));
        assertFalse(accepted(vmUrl(), null, null));
    }

    @Test
    void theViewPresentsTheAccountOfTheBrokerTheFactorySelected() {
        configure("", false);
        parent = parentWithClients("harmony-broker-two.xml");
        parent.refresh();

        HarmonyEmbeddedBrokerService product = assertInstanceOf(HarmonyEmbeddedBrokerService.class, parent.getBean("brokerFactory"));
        HarmonyEmbeddedBrokerService second = assertInstanceOf(HarmonyEmbeddedBrokerService.class,
                BrokerRegistry.getInstance().lookup(brokerName + "-second"));
        assertTrue(product.isStarted());
        assertTrue(second.isStarted());
        assertNotEquals(product.installedJmsPassword(), second.installedJmsPassword());
        assertEquals(product.installedJmsPassword(), parent.getBean(HarmonyBrokerClientAccounts.class).jmsPassword());
        assertTrue(accepted(parent.getBean(ActiveMQConnectionFactory.class)));
        assertFalse(accepted(vmUrl(), JMS_USER, second.installedJmsPassword()));
    }

    @Test
    void aNativeBrokerGetsTheConfiguredAccountAndTheNoticeOnce() {
        configure(CONFIGURED_PASSWORD, false);
        parent = parentWithClients("native-broker.xml");
        parent.refresh();

        Object product = parent.getBean("brokerFactory");
        assertInstanceOf(XBeanBrokerService.class, product);
        assertFalse(product instanceof HarmonyEmbeddedBrokerService);
        assertEquals(CONFIGURED_PASSWORD, parent.getBean(HarmonyBrokerClientAccounts.class).jmsPassword());
        assertEquals(List.of(NOTICE), notices());
        assertFalse(accepted(parent.getBean(ActiveMQConnectionFactory.class)));
        assertTrue(accepted(vmUrl(), "native-user", "native-secret"));
    }

    @Test
    void anExternalArmGetsTheConfiguredAccountInSilenceAndNeverReadsTheFlag() {
        configure(CONFIGURED_PASSWORD, JmxBrokerState.EXTERNAL.authentication());
        parent = new AnnotationConfigApplicationContext();
        parent.getBeanFactory().registerSingleton("domibusPropertyProvider", properties);
        parent.getBeanFactory().registerSingleton("harmonyProvenance", (HarmonyPropertyProvenance) key -> false);
        parent.registerBean("brokerFactory", Object.class, Object::new);
        parent.register(HarmonyBrokerAccounts.class, HarmonyBrokerClientAccounts.class);
        parent.refresh();

        HarmonyBrokerClientAccounts view = parent.getBean(HarmonyBrokerClientAccounts.class);
        assertEquals(CONFIGURED_PASSWORD, view.jmsPassword());
        assertNull(view.jmxAccount());
        assertTrue(notices().isEmpty());
    }

    @Test
    void aDisabledStartInstallsTheContributionAndStartsNothing() {
        configure(CONFIGURED_PASSWORD, false);
        parent = parentWithClients("harmony-broker-not-started.xml");
        parent.refresh();

        HarmonyEmbeddedBrokerService product = assertInstanceOf(HarmonyEmbeddedBrokerService.class, parent.getBean("brokerFactory"));
        assertEquals(CONFIGURED_PASSWORD, product.installedJmsPassword());
        assertFalse(product.isStarted());
        assertNull(BrokerRegistry.getInstance().lookup(brokerName));
        assertFalse(accepted(parent.getBean(ActiveMQConnectionFactory.class)));
    }

    @Test
    void annotationProcessingComposesOnce() {
        configure(CONFIGURED_PASSWORD, true);
        parent = parentWithClients("harmony-broker-annotated.xml");
        parent.refresh();

        HarmonyEmbeddedBrokerService product = assertInstanceOf(HarmonyEmbeddedBrokerService.class, parent.getBean("brokerFactory"));
        assertTrue(product.isStarted());
        assertEquals(List.of(SimpleAuthenticationPlugin.class), pluginClasses(product));
        assertInstanceOf(HarmonyEmbeddedJmxAuthentication.class, product.getManagementContext().getEnvironment().get(JMXConnectorServer.AUTHENTICATOR));
        assertEquals(1, product.getManagementContext().getEnvironment().size());
        assertTrue(accepted(parent.getBean(ActiveMQConnectionFactory.class)));
    }

    @Test
    void aMissingChoiceFailsTheParentsRefreshBeforeAnyStart() {
        configure(CONFIGURED_PASSWORD, false);
        parent = parentWithClients("harmony-broker-missing-choice.xml");

        BeanCreationException refusal = assertThrows(BeanCreationException.class, () -> parent.refresh());

        assertEquals("The HarmonyEmbeddedBrokerService element needs jmxAuthentication set to HARMONY or OPERATOR.", refusal.getRootCause().getMessage());
        assertNull(BrokerRegistry.getInstance().lookup(brokerName));
        assertFalse(accepted(vmUrl(), JMS_USER, CONFIGURED_PASSWORD));
    }

    @Test
    void aForeignAuthenticatorFailsTheParentsRefreshBeforeAnyStart() {
        configure(CONFIGURED_PASSWORD, true);
        parent = parentWithClients("harmony-broker-foreign-authenticator.xml");

        BeanCreationException refusal = assertThrows(BeanCreationException.class, () -> parent.refresh());

        assertEquals("The management context of the embedded message broker already carries a JMX authenticator while jmxAuthentication is HARMONY: remove that authenticator or set jmxAuthentication to OPERATOR.",
                refusal.getRootCause().getMessage());
        assertNull(BrokerRegistry.getInstance().lookup(brokerName));
        assertFalse(accepted(vmUrl(), JMS_USER, CONFIGURED_PASSWORD));
    }

    @Test
    void aConsumerFailingAfterTheFactoryLeavesTheBrokerStopped() {
        configure(CONFIGURED_PASSWORD, false);
        parent = parentWithClients("harmony-broker-managed.xml");
        AtomicReference<EmbeddedDomibusBrokerFactoryBean> factory = new AtomicReference<>();
        parent.getBeanFactory().addBeanPostProcessor(new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof EmbeddedDomibusBrokerFactoryBean created) {
                    factory.set(created);
                }
                return bean;
            }
        });
        parent.registerBean("failingConsumer", Object.class, () -> {
            throw new IllegalStateException("a consumer created after the broker fails");
        });

        BeanCreationException failure = assertThrows(BeanCreationException.class, () -> parent.refresh());

        assertEquals("a consumer created after the broker fails", failure.getRootCause().getMessage());
        assertNotNull(factory.get());
        assertTrue(factory.get().getBroker().isStopped());
        assertNull(BrokerRegistry.getInstance().lookup(brokerName));
        assertFalse(accepted(vmUrl(), JMS_USER, CONFIGURED_PASSWORD));
    }

    @Test
    void aNormalCloseClosesTheConnectionBeforeTheBrokerStops() throws Exception {
        configure(CONFIGURED_PASSWORD, false);
        parent = parentWithClients("harmony-broker-managed.xml");
        parent.refresh();
        HarmonyEmbeddedBrokerService product = assertInstanceOf(HarmonyEmbeddedBrokerService.class, parent.getBean("brokerFactory"));
        ConnectionOwner owner = parent.getBean(ConnectionOwner.class);
        owner.observe(product);
        Connection connection = owner.createConnection();
        connection.start();
        Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
        assertNotNull(session);
        assertTrue(product.isStarted());

        parent.close();
        parent = null;

        assertEquals(Boolean.TRUE, owner.brokerStartedAtClose());
        assertTrue(product.isStopped());
        assertNull(BrokerRegistry.getInstance().lookup(brokerName));
    }

    @Test
    void anOperatorJmsChannelOverAnotherAccountIsRefusedAtTheFirstConnection() {
        configure(CONFIGURED_PASSWORD, false);
        parent = parentWithClients("harmony-broker-operator-jms.xml");
        parent.refresh();

        HarmonyEmbeddedBrokerService product = assertInstanceOf(HarmonyEmbeddedBrokerService.class, parent.getBean("brokerFactory"));
        assertTrue(product.isStarted());
        assertNull(product.installedJmsPassword());
        assertEquals(CONFIGURED_PASSWORD, parent.getBean(HarmonyBrokerClientAccounts.class).jmsPassword());
        assertTrue(notices().isEmpty());
        assertFalse(accepted(parent.getBean(ActiveMQConnectionFactory.class)));
        assertTrue(accepted(vmUrl(), "other-user", "other-secret"));
    }

    /** The raw client, shaped like production's: it takes its password from the view. */
    static final class ViewFedConnectionFactory extends ActiveMQConnectionFactory {
        ViewFedConnectionFactory(HarmonyBrokerClientAccounts harmonyBrokerClientAccounts) {
            super(vmUrl());
            setUserName(JMS_USER);
            setPassword(harmonyBrokerClientAccounts.jmsPassword());
        }
    }

    /**
     * The owner of the real connection. Its close is Spring's destroy callback, and it records
     * there whether the broker it was told to watch is still started.
     */
    static final class ConnectionOwner extends SingleConnectionFactory {
        private BrokerService observedBroker;
        private Boolean brokerStartedAtClose;

        ConnectionOwner(ViewFedConnectionFactory target) {
            super(target);
        }

        void observe(BrokerService broker) {
            this.observedBroker = broker;
        }

        Boolean brokerStartedAtClose() {
            return brokerStartedAtClose;
        }

        @Override
        public void destroy() {
            brokerStartedAtClose = observedBroker != null && observedBroker.isStarted();
            super.destroy();
        }
    }

    private void configure(String jmsPassword, Object authentication) {
        new Expectations() {{
            properties.getProperty(ACTIVE_MQ_USERNAME); result = JMS_USER;
            properties.getProperty(ACTIVE_MQ_PASSWORD); result = jmsPassword;
            properties.getProperty(ACTIVE_MQ_JMX_USER); result = null;
            properties.getProperty(ACTIVE_MQ_JMX_PASSWORD); result = null;
            properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); minTimes = 0;
            result = authentication;
            properties.getProperty(PROP_MAX_BROWSE_SIZE); minTimes = 0;
            result = "0";
        }};
    }

    /**
     * The two clients are registered before the factory and the view, as direct definitions,
     * so that only the dependency through the view orders their creation and destruction.
     */
    private AnnotationConfigApplicationContext parentWithClients(String fixture) {
        AnnotationConfigApplicationContext result = new AnnotationConfigApplicationContext();
        result.getBeanFactory().registerSingleton("domibusPropertyProvider", properties);
        result.getBeanFactory().registerSingleton("harmonyProvenance", (HarmonyPropertyProvenance) key -> false);
        result.registerBean(ViewFedConnectionFactory.class);
        result.registerBean(ConnectionOwner.class);
        result.registerBean("brokerFactory", EmbeddedDomibusBrokerFactoryBean.class,
                () -> new EmbeddedDomibusBrokerFactoryBean(new ClassPathResource(fixture, getClass())));
        result.register(HarmonyBrokerAccounts.class, HarmonyBrokerClientAccounts.class);
        return result;
    }

    private static String vmUrl() {
        return "vm://" + System.getProperty(BROKER_NAME_PROPERTY) + "?create=false";
    }

    private static List<Class<?>> pluginClasses(BrokerService broker) {
        List<Class<?>> classes = new ArrayList<>();
        for (BrokerPlugin plugin : broker.getPlugins()) {
            classes.add(plugin.getClass());
        }
        return classes;
    }

    private List<String> notices() {
        return noticeLog.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    private static Logger noticeLogger() {
        return (Logger) LoggerFactory.getLogger(HarmonyBrokerClientAccounts.class);
    }
}
