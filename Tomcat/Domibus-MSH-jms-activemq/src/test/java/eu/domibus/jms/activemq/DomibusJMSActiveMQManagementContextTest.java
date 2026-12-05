package eu.domibus.jms.activemq;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyProvenance;
import mockit.Expectations;
import mockit.Injectable;
import mockit.integration.junit5.JMockitExtension;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import javax.net.ssl.SSLContext;
import java.nio.file.Path;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(JMockitExtension.class)
class DomibusJMSActiveMQManagementContextTest {
    private static final String SERVICE_URL = "service:jmx:rmi:///jndi/rmi://localhost:1199/jmxrmi";
    private static final String ALL_SPACE_PASSWORD = "   ";

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;
    private AnnotationConfigApplicationContext context;
    private SSLContext previousDefault;

    @BeforeEach
    void captureDefaultContext() throws Exception {
        previousDefault = SSLContext.getDefault();
    }

    @AfterEach
    void restoreDefaultContextAndCloseSpring() {
        SSLContext.setDefault(previousDefault);
        if (context != null) {
            context.close();
        }
    }

    @Test
    void theMutualPostureIsInstalledBeforeTheConsumersBuildTheirBroker() throws Exception {
        configured("mutual", ALL_SPACE_PASSWORD);
        context = build();
        context.refresh();
        assertNotSame(previousDefault, SSLContext.getDefault());
        assertEquals(1, brokerCluster().size());
    }

    @Test
    void thePlainPostureReachesTheMapWithTheAllSpacePassword() throws Exception {
        configured("disabled", ALL_SPACE_PASSWORD);
        context = build();
        context.refresh();
        assertSame(previousDefault, SSLContext.getDefault());
        assertEquals(1, brokerCluster().size());
    }

    @Test
    void anEmptyPasswordIsRefusedUnderThePlainPosture() throws Exception {
        configured("disabled", "");
        context = build();
        BeanCreationException refusal = assertThrows(BeanCreationException.class, () -> context.refresh());
        Throwable cause = refusal.getRootCause();
        assertInstanceOf(IllegalStateException.class, cause);
        assertEquals("The message broker JMX account is incomplete: set both HARMONY_BROKER_JMX_USER and HARMONY_BROKER_JMX_PASSWORD, or neither.", cause.getMessage());
    }

    private List<?> brokerCluster() throws Exception {
        DomibusJMSActiveMQConnectionManager manager = context.getBean(DomibusJMSActiveMQConnectionManager.class);
        return (List<?>) FieldUtils.readField(manager, "brokerCluster", true);
    }

    private AnnotationConfigApplicationContext build() {
        AnnotationConfigApplicationContext result = new AnnotationConfigApplicationContext();
        result.getBeanFactory().registerSingleton("domibusPropertyProvider", domibusPropertyProvider);
        result.getBeanFactory().registerSingleton("harmonyProvenance", (HarmonyPropertyProvenance) key -> false);
        result.getBeanFactory().registerSingleton("brokerFactory", new Object());
        result.getBeanFactory().registerSingleton(DomibusJMSActiveMQConfiguration.MQ_CONNECTION_FACTORY,
                new ActiveMQConnectionFactory("vm://harmony-test?create=false"));
        result.register(DomibusJMSActiveMQConfiguration.class, DomibusJMSActiveMQConnectionManager.class,
                HarmonyBrokerManagementTls.class, HarmonyBrokerAccounts.class, HarmonyBrokerClientAccounts.class);
        return result;
    }

    private void configured(String mode, String password) throws Exception {
        String identity = Path.of(DomibusJMSActiveMQManagementContextTest.class.getResource("broker-identity.p12").toURI()).toString();
        new Expectations() {{
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_JMS_CONNECTION_FACTORY_SESSION_CACHE_SIZE);
            result = 1;
            minTimes = 0;
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_JMS_CONNECTION_FACTORY_MAX_POOL_SIZE);
            result = 1;
            minTimes = 0;
            domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_TLS_MODE);
            result = mode;
            domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_USER);
            result = "harmony-ap";
            domibusPropertyProvider.getProperty(ACTIVE_MQ_JMX_PASSWORD);
            result = password;
            domibusPropertyProvider.getCommaSeparatedPropertyValues(ACTIVE_MQ_JMXURL);
            result = List.of(SERVICE_URL);
            minTimes = 0;
            domibusPropertyProvider.getCommaSeparatedPropertyValues(ACTIVE_MQ_BROKER_NAME);
            result = List.of("localhost");
            minTimes = 0;
            domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_KEY_STORE);
            result = identity;
            minTimes = 0;
            domibusPropertyProvider.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);
            result = "broker-test-identity";
            minTimes = 0;
        }};
    }
}
