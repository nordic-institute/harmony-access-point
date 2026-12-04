package eu.domibus.core.clustering;

import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.DomibusJMSConstants;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jms.listener.DefaultMessageListenerContainer;
import org.springframework.jms.support.destination.DestinationResolver;
import org.springframework.jms.support.destination.DynamicDestinationResolver;
import org.springframework.jms.support.destination.JndiDestinationResolver;

import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Session;
import jakarta.jms.Topic;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static eu.domibus.jms.spi.InternalJMSConstants.CLUSTER_COMMAND_TOPIC;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The command listener container is built by its configuration and initialized by Spring, and
 * each case runs that configuration in a Spring context because only the managed lifecycle shows
 * an initialization the factory adds on top of Spring's own: invokers already scheduled before
 * Spring's callback, then more consumers started than the configured concurrency. A direct call
 * to the factory initializes once and cannot tell.
 *
 * @author Cosmin Baciu
 * @since 4.2
 */
@ExtendWith(MockitoExtension.class)
public class ControllerListenerConfigurationTest {

    private static final String CONTROLLER_LISTENER = "controllerListener";

    private static final String INTERNAL_DESTINATION_RESOLVER = "internalDestinationResolver";

    private static final long CONSUMERS_STARTED_TIMEOUT_SECONDS = 5;

    private static final long EMPTY_RECEIVE_WAIT_MILLIS = 100;

    @Mock
    ConnectionFactory connectionFactory;

    @Mock
    Connection connection;

    @Mock
    Session session;

    @Mock
    Topic commandTopic;

    @Mock
    ControllerListenerService controllerListenerService;

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Test
    public void springInitializesTheSingleConsumerRangeOnceWithoutAnInternalResolver() throws Exception {
        assertInitializedOnceAndStarted("1-1", Optional.empty(), 1, 1);
    }

    @Test
    public void springInitializesAConsumerRangeOnceWithTheInternalResolverAlreadySet() throws Exception {
        assertInitializedOnceAndStarted("2-3", Optional.of(new JndiDestinationResolver()), 2, 3);
    }

    private void assertInitializedOnceAndStarted(String concurrency, Optional<JndiDestinationResolver> internalResolver,
                                                 int minimumConsumers, int maximumConsumers) throws Exception {
        List<MessageConsumer> createdConsumers = new CopyOnWriteArrayList<>();
        CountDownLatch minimumCreated = new CountDownLatch(minimumConsumers);
        when(domibusPropertyProvider.getProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_JMS_INTERNAL_COMMAND_CONCURENCY)).thenReturn(concurrency);
        when(connectionFactory.createConnection()).thenReturn(connection);
        when(connection.createSession(anyBoolean(), anyInt())).thenReturn(session);
        when(session.createConsumer(commandTopic, null, false)).thenAnswer(invocation -> {
            MessageConsumer consumer = mock(MessageConsumer.class);
            when(consumer.receive(anyLong())).thenAnswer(receive -> nothingAfterABoundedWait());
            createdConsumers.add(consumer);
            minimumCreated.countDown();
            return consumer;
        });
        InitializationWitness witness = new InitializationWitness();

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            ConfigurableListableBeanFactory beanFactory = context.getBeanFactory();
            beanFactory.registerSingleton(DomibusJMSConstants.DOMIBUS_JMS_CONNECTION_FACTORY, connectionFactory);
            beanFactory.registerSingleton(CLUSTER_COMMAND_TOPIC, commandTopic);
            beanFactory.registerSingleton("controllerListenerService", controllerListenerService);
            beanFactory.registerSingleton("domibusPropertyProvider", domibusPropertyProvider);
            internalResolver.ifPresent(resolver -> beanFactory.registerSingleton(INTERNAL_DESTINATION_RESOLVER, resolver));
            beanFactory.addBeanPostProcessor(witness);
            context.register(ControllerListenerConfiguration.class);
            context.refresh();

            DefaultMessageListenerContainer container = context.getBean(CONTROLLER_LISTENER, DefaultMessageListenerContainer.class);
            Assertions.assertSame(container, witness.beforeInitialization);
            Assertions.assertSame(container, witness.afterInitialization);
            Assertions.assertEquals(0, witness.scheduledBeforeInitialization, "invokers scheduled before Spring initialized the container");
            Assertions.assertEquals(minimumConsumers, witness.scheduledAfterInitialization, "invokers scheduled by Spring's initialization");
            if (internalResolver.isPresent()) {
                Assertions.assertSame(internalResolver.get(), witness.resolverAtInitialization);
            } else {
                Assertions.assertInstanceOf(DynamicDestinationResolver.class, witness.resolverAtInitialization);
            }

            Assertions.assertTrue(minimumCreated.await(CONSUMERS_STARTED_TIMEOUT_SECONDS, TimeUnit.SECONDS), "consumers started by the lifecycle");
            Assertions.assertTrue(container.isRunning());
            Assertions.assertEquals(minimumConsumers, createdConsumers.size());
            Assertions.assertEquals(minimumConsumers, container.getConcurrentConsumers());
            Assertions.assertEquals(maximumConsumers, container.getMaxConcurrentConsumers());
            Assertions.assertTrue(container.isSessionTransacted());
            Assertions.assertEquals(Session.SESSION_TRANSACTED, container.getSessionAcknowledgeMode());
            Assertions.assertTrue(container.isPubSubDomain());
            Assertions.assertFalse(container.isSubscriptionDurable());
            Assertions.assertSame(controllerListenerService, container.getMessageListener());
            Assertions.assertSame(commandTopic, container.getDestination());
        }

        for (MessageConsumer consumer : createdConsumers) {
            verify(consumer).close();
        }
    }

    private static Message nothingAfterABoundedWait() throws InterruptedException {
        TimeUnit.MILLISECONDS.sleep(EMPTY_RECEIVE_WAIT_MILLIS);
        return null;
    }

    private static final class InitializationWitness implements BeanPostProcessor {

        private Object beforeInitialization;

        private Object afterInitialization;

        private int scheduledBeforeInitialization = -1;

        private int scheduledAfterInitialization = -1;

        private DestinationResolver resolverAtInitialization;

        @Override
        public Object postProcessBeforeInitialization(Object bean, String beanName) {
            if (CONTROLLER_LISTENER.equals(beanName)) {
                DefaultMessageListenerContainer container = (DefaultMessageListenerContainer) bean;
                beforeInitialization = container;
                scheduledBeforeInitialization = container.getScheduledConsumerCount();
                resolverAtInitialization = container.getDestinationResolver();
            }
            return bean;
        }

        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName) {
            if (CONTROLLER_LISTENER.equals(beanName)) {
                afterInitialization = bean;
                scheduledAfterInitialization = ((DefaultMessageListenerContainer) bean).getScheduledConsumerCount();
            }
            return bean;
        }
    }
}
