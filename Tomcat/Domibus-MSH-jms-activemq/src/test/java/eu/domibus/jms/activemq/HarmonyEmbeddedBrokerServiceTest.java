package eu.domibus.jms.activemq;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.property.DomibusPropertyProvider;
import mockit.Expectations;
import mockit.Injectable;
import org.apache.activemq.broker.BrokerPlugin;
import org.apache.activemq.broker.BrokerRegistry;
import org.apache.activemq.broker.util.TimeStampingBrokerPlugin;
import org.apache.activemq.security.AuthorizationPlugin;
import org.apache.activemq.security.SimpleAuthenticationPlugin;
import org.apache.xbean.spring.context.ResourceXmlApplicationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import mockit.integration.junit5.JMockitExtension;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ClassPathResource;

import javax.management.remote.JMXAuthenticator;
import javax.management.remote.JMXConnectorServer;
import javax.security.auth.Subject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_AUTHENTICATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_USER;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_USERNAME;
import static eu.domibus.jms.activemq.HarmonyBrokerConnectionAttempt.accepted;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(JMockitExtension.class)
class HarmonyEmbeddedBrokerServiceTest {
    private static final String BROKER_NAME_PROPERTY = "harmony.test.broker.name";
    private static final String CUSTOM_ENTRY = "harmony.test.entry";
    private static final String JMS_USER = "ap-client";
    private static final String CONFIGURED_PASSWORD = "the operator's own #{broker} ${password} := kept";
    private static final String ALL_SPACE_PASSWORD = "   ";
    private static final String NO_CONNECTOR_WARNING = "JMX authentication is selected but JMX is disabled on the embedded broker,"
            + " HARMONY_BROKER_JMX_ENABLED=false: there is no connector to protect";
    private static final AtomicInteger CASES = new AtomicInteger();

    @Injectable
    DomibusPropertyProvider properties;
    private String brokerName;
    private GenericApplicationContext parent;
    private ResourceXmlApplicationContext child;
    private ListAppender<ILoggingEvent> emittedLog;

    @BeforeEach
    void nameTheBrokerAndCaptureTheLog() {
        brokerName = "harmony-broker-case-" + CASES.incrementAndGet();
        System.setProperty(BROKER_NAME_PROPERTY, brokerName);
        emittedLog = new ListAppender<>();
        emittedLog.start();
        logger().addAppender(emittedLog);
    }

    @AfterEach
    void closeTheContextsAndReleaseTheLog() {
        if (child != null) {
            child.close();
        }
        if (parent != null) {
            parent.close();
        }
        System.clearProperty(BROKER_NAME_PROPERTY);
        logger().detachAppender(emittedLog);
        emittedLog.stop();
    }

    @Test
    void aStartedBrokerAcceptsTheInstalledPasswordAndRefusesAnyOther() {
        configure(CONFIGURED_PASSWORD, null, null, false);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        assertTrue(broker.isStarted());
        assertTrue(accepted("vm://" + brokerName + "?create=false", JMS_USER, broker.installedJmsPassword()));
        assertFalse(accepted("vm://" + brokerName + "?create=false", JMS_USER, "not the installed password"));
        assertFalse(accepted("vm://" + brokerName + "?create=false", null, null));
    }

    @Test
    void theInstalledPluginIsFirstAndTheDeclaredOnesKeepTheirOrder() {
        configure(CONFIGURED_PASSWORD, null, null, false);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        assertEquals(List.of(SimpleAuthenticationPlugin.class, AuthorizationPlugin.class, TimeStampingBrokerPlugin.class),
                pluginClasses(broker));
    }

    @Test
    void aCustomEnvironmentEntrySurvivesBesideTheAuthenticator() {
        configure(CONFIGURED_PASSWORD, null, null, true);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        Map<String, ?> environment = broker.getManagementContext().getEnvironment();
        assertEquals("kept", environment.get(CUSTOM_ENTRY));
        assertInstanceOf(HarmonyEmbeddedJmxAuthentication.class, environment.get(JMXConnectorServer.AUTHENTICATOR));
        assertEquals(2, environment.size());
    }

    @Test
    void aForeignAuthenticatorIsRefusedBeforeAnyStartOrInstallation() {
        configure(CONFIGURED_PASSWORD, null, null, true);
        AtomicReference<HarmonyEmbeddedBrokerService> created = new AtomicReference<>();
        BeanCreationException refusal = assertThrows(BeanCreationException.class, () -> loadCapturing("harmony-broker-foreign-authenticator.xml", created));
        assertEquals("The management context of the embedded message broker already carries a JMX authenticator while jmxAuthentication is HARMONY: remove that authenticator or set jmxAuthentication to OPERATOR.",
                refusal.getRootCause().getMessage());
        HarmonyEmbeddedBrokerService broker = created.get();
        assertNotNull(broker);
        assertFalse(broker.isStarted());
        assertNull(BrokerRegistry.getInstance().lookup(brokerName));
        assertEquals(List.of(AuthorizationPlugin.class, TimeStampingBrokerPlugin.class), pluginClasses(broker));
        assertInstanceOf(ForeignAuthenticator.class, broker.getManagementContext().getEnvironment().get(JMXConnectorServer.AUTHENTICATOR));
        assertNull(broker.installedJmsPassword());
        assertNull(broker.installedJmxAccount());
    }

    @Test
    void theJmsOnlyChoiceInstallsTheJmsChannelAndTouchesNoJmx() {
        configure(CONFIGURED_PASSWORD, null, null, JmxBrokerState.EXTERNAL.authentication());
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-jms-only.xml");
        assertEquals(CONFIGURED_PASSWORD, broker.installedJmsPassword());
        assertEquals(List.of(SimpleAuthenticationPlugin.class, AuthorizationPlugin.class), pluginClasses(broker));
        assertNull(broker.installedJmxAccount());
        assertEquals(Map.of(CUSTOM_ENTRY, "kept"), broker.getManagementContext().getEnvironment());
    }

    @Test
    void theJmxOnlyChoiceInstallsTheJmxChannelAndTouchesNoJms() {
        configure(CONFIGURED_PASSWORD, null, null, true);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-jmx-only.xml");
        assertNull(broker.installedJmsPassword());
        assertEquals(List.of(AuthorizationPlugin.class), pluginClasses(broker));
        assertNotNull(broker.installedJmxAccount());
        assertInstanceOf(HarmonyEmbeddedJmxAuthentication.class, broker.getManagementContext().getEnvironment().get(JMXConnectorServer.AUTHENTICATOR));
    }

    @Test
    void aSecondInitializationComposesNothingAgain() throws Exception {
        configure(CONFIGURED_PASSWORD, null, null, true);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        Object authenticator = broker.getManagementContext().getEnvironment().get(JMXConnectorServer.AUTHENTICATOR);
        HarmonyBrokerAccounts.JmxAccount account = broker.installedJmxAccount();
        broker.afterPropertiesSet();
        assertEquals(List.of(SimpleAuthenticationPlugin.class, AuthorizationPlugin.class, TimeStampingBrokerPlugin.class),
                pluginClasses(broker));
        assertSame(authenticator, broker.getManagementContext().getEnvironment().get(JMXConnectorServer.AUTHENTICATOR));
        assertSame(account, broker.installedJmxAccount());
        assertTrue(broker.isStarted());
    }

    @Test
    void aConfiguredPasswordIsInstalledAsItIs() {
        configure(CONFIGURED_PASSWORD, null, null, false);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        assertSame(CONFIGURED_PASSWORD, broker.installedJmsPassword());
        assertTrue(accepted("vm://" + brokerName + "?create=false", JMS_USER, CONFIGURED_PASSWORD));
    }

    @Test
    void anAllSpacePasswordIsInstalledAsItIs() {
        configure(ALL_SPACE_PASSWORD, null, null, false);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        assertEquals(ALL_SPACE_PASSWORD, broker.installedJmsPassword());
        assertTrue(accepted("vm://" + brokerName + "?create=false", JMS_USER, ALL_SPACE_PASSWORD));
        assertFalse(accepted("vm://" + brokerName + "?create=false", JMS_USER, ""));
    }

    @Test
    void withoutAConfiguredPasswordTheInstalledOneIsGeneratedForThisStartAndNeverLogged() {
        configure("", null, null, false);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        String installed = broker.installedJmsPassword();
        assertEquals(32, installed.length());
        assertTrue(installed.chars().allMatch(character -> character >= 32 && character <= 126));
        assertSame(installed, broker.installedJmsPassword());
        assertTrue(accepted("vm://" + brokerName + "?create=false", JMS_USER, installed));
        assertEquals(1, emittedLog.list.stream()
                        .filter(event -> event.getLevel() == Level.DEBUG && event.getFormattedMessage().contains(JMS_USER))
                        .count(),
                "the installation must log its announcement at DEBUG naming the user, or this sweep proves nothing");
        assertTrue(emittedLog.list.stream().noneMatch(event -> event.getFormattedMessage().contains(installed)),
                "the generated password must exist only in memory");
    }

    @Test
    void withoutAConfiguredPairTheInstalledJmxAccountIsGenerated() {
        configure(CONFIGURED_PASSWORD, null, null, true);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        HarmonyBrokerAccounts.JmxAccount account = broker.installedJmxAccount();
        assertEquals("harmony-ap", account.username());
        assertEquals(32, account.password().length());
        assertTrue(account.password().chars().allMatch(character -> character >= 32 && character <= 126));
        assertSame(account, broker.installedJmxAccount());
        assertFalse(account.toString().contains(account.password()));
        assertTrue(emittedLog.list.stream().noneMatch(event -> event.getFormattedMessage().contains(account.password())));
    }

    @Test
    void aConfiguredPairIsInstalledAsItIs() {
        configure(CONFIGURED_PASSWORD, "jmx-operator", ALL_SPACE_PASSWORD, true);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        assertEquals("jmx-operator", broker.installedJmxAccount().username());
        assertEquals(ALL_SPACE_PASSWORD, broker.installedJmxAccount().password());
        JMXAuthenticator authenticator = (JMXAuthenticator) broker.getManagementContext().getEnvironment().get(JMXConnectorServer.AUTHENTICATOR);
        assertNotNull(authenticator.authenticate(new String[]{"jmx-operator", ALL_SPACE_PASSWORD}));
        assertThrows(SecurityException.class, () -> authenticator.authenticate(new String[]{"jmx-operator", ""}));
    }

    @Test
    void theFlagFalseInstallsNothingOnJmx() {
        configure(CONFIGURED_PASSWORD, null, null, false);
        HarmonyEmbeddedBrokerService broker = load("harmony-broker-managed.xml");
        assertNull(broker.installedJmxAccount());
        assertEquals(Map.of(CUSTOM_ENTRY, "kept"), broker.getManagementContext().getEnvironment());
        assertTrue(warnings().isEmpty());
    }

    @Test
    void theFlagTrueWithJmxOffWarnsOnceAndInstallsNothing() throws Exception {
        configure(CONFIGURED_PASSWORD, null, null, true);
        HarmonyEmbeddedBrokerService broker = unstartedBroker(new HarmonyBrokerAccounts(properties), "HARMONY", "HARMONY");
        broker.afterPropertiesSet();
        assertEquals(List.of(NO_CONNECTOR_WARNING), warnings());
        assertNull(broker.installedJmxAccount());
        assertNull(broker.getManagementContext().getEnvironment());
        assertEquals(CONFIGURED_PASSWORD, broker.installedJmsPassword());
    }

    @Test
    void aMissingAccountsReferenceIsRefusedBeforeAnyInstallation() {
        HarmonyEmbeddedBrokerService broker = unstartedBroker(null, "HARMONY", "HARMONY");
        assertEquals("The HarmonyEmbeddedBrokerService element needs accounts set to a reference to the harmonyBrokerAccounts bean.",
                assertThrows(IllegalStateException.class, broker::afterPropertiesSet).getMessage());
        assertNull(broker.getPlugins());
    }

    @Test
    void aMissingChoiceIsRefusedNamingItsAttribute() {
        configure(CONFIGURED_PASSWORD, null, null, true);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(properties);
        assertEquals("The HarmonyEmbeddedBrokerService element needs jmsAuthentication set to HARMONY or OPERATOR.",
                assertThrows(IllegalStateException.class, unstartedBroker(accounts, null, "HARMONY")::afterPropertiesSet).getMessage());
        assertEquals("The HarmonyEmbeddedBrokerService element needs jmxAuthentication set to HARMONY or OPERATOR.",
                assertThrows(IllegalStateException.class, unstartedBroker(accounts, "OPERATOR", null)::afterPropertiesSet).getMessage());
    }

    @Test
    void aWordThatIsNotOneOfTheTwoIsRefusedBeforeAnyInstallation() {
        configure("", null, null, true);
        HarmonyBrokerAccounts accounts = new HarmonyBrokerAccounts(properties);
        HarmonyEmbeddedBrokerService lowerCase = unstartedBroker(accounts, "harmony", "HARMONY");
        assertEquals("The HarmonyEmbeddedBrokerService element needs jmsAuthentication set to HARMONY or OPERATOR.",
                assertThrows(IllegalStateException.class, lowerCase::afterPropertiesSet).getMessage());
        HarmonyEmbeddedBrokerService mixedCase = unstartedBroker(accounts, "HARMONY", "Operator");
        assertEquals("The HarmonyEmbeddedBrokerService element needs jmxAuthentication set to HARMONY or OPERATOR.",
                assertThrows(IllegalStateException.class, mixedCase::afterPropertiesSet).getMessage());
        assertNull(mixedCase.installedJmsPassword());
        assertNull(mixedCase.getPlugins());
    }

    /** A JMX authenticator a configuration may put in the management context on its own. */
    public static final class ForeignAuthenticator implements JMXAuthenticator {
        @Override
        public Subject authenticate(Object credentials) {
            throw new SecurityException("foreign");
        }
    }

    private void configure(String jmsPassword, String jmxUsername, String jmxPassword, Object authentication) {
        new Expectations() {{
            properties.getProperty(ACTIVE_MQ_USERNAME); result = JMS_USER;
            properties.getProperty(ACTIVE_MQ_PASSWORD); result = jmsPassword;
            properties.getProperty(ACTIVE_MQ_JMX_USER); result = jmxUsername;
            properties.getProperty(ACTIVE_MQ_JMX_PASSWORD); result = jmxPassword;
            properties.getBooleanProperty(ACTIVE_MQ_JMX_AUTHENTICATION); minTimes = 0;
            result = authentication;
        }};
    }

    private GenericApplicationContext parent() {
        parent = new GenericApplicationContext();
        parent.getBeanFactory().registerSingleton("domibusPropertyProvider", properties);
        parent.getBeanFactory().registerSingleton("harmonyBrokerAccounts", new HarmonyBrokerAccounts(properties));
        parent.refresh();
        return parent;
    }

    private HarmonyEmbeddedBrokerService load(String fixture) {
        child = new ResourceXmlApplicationContext(new ClassPathResource(fixture, getClass()), parent());
        return child.getBean(HarmonyEmbeddedBrokerService.class);
    }

    /** The refusal cases observe the instance Spring created and then failed to initialize. */
    private void loadCapturing(String fixture, AtomicReference<HarmonyEmbeddedBrokerService> created) {
        BeanPostProcessor capture = new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof HarmonyEmbeddedBrokerService broker) {
                    created.set(broker);
                }
                return bean;
            }
        };
        BeanFactoryPostProcessor registration = beanFactory -> beanFactory.addBeanPostProcessor(capture);
        child = new ResourceXmlApplicationContext(new ClassPathResource(fixture, getClass()), List.of(), parent(), List.of(registration));
    }

    private HarmonyEmbeddedBrokerService unstartedBroker(HarmonyBrokerAccounts accounts, String jmsAuthentication, String jmxAuthentication) {
        HarmonyEmbeddedBrokerService broker = new HarmonyEmbeddedBrokerService();
        broker.setBrokerName(brokerName);
        broker.setPersistent(false);
        broker.setSchedulerSupport(false);
        broker.setUseShutdownHook(false);
        broker.setUseJmx(false);
        broker.setStart(false);
        broker.setAccounts(accounts);
        broker.setJmsAuthentication(jmsAuthentication);
        broker.setJmxAuthentication(jmxAuthentication);
        return broker;
    }

    private static List<Class<?>> pluginClasses(HarmonyEmbeddedBrokerService broker) {
        List<Class<?>> classes = new ArrayList<>();
        for (BrokerPlugin plugin : broker.getPlugins()) {
            classes.add(plugin.getClass());
        }
        return classes;
    }

    private List<String> warnings() {
        return emittedLog.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    private static Logger logger() {
        return (Logger) LoggerFactory.getLogger(HarmonyEmbeddedBrokerService.class);
    }
}
