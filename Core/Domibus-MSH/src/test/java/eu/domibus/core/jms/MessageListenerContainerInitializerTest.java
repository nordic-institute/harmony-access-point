package eu.domibus.core.jms;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.plugin.BackendConnectorService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.DomibusJMSConstants;
import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.earchive.listener.EArchiveListener;
import eu.domibus.core.earchive.listener.EArchiveNotificationDlqListener;
import eu.domibus.core.earchive.listener.EArchiveNotificationListener;
import eu.domibus.core.ebms3.sender.MessageErrorHandler;
import eu.domibus.core.ebms3.sender.MessageSenderListener;
import eu.domibus.core.jms.multitenancy.DomainMessageListenerContainerFactory;
import eu.domibus.core.jms.multitenancy.DomainMessageListenerContainerFactoryImpl;
import eu.domibus.core.jms.multitenancy.DomainMessageListenerContainerImpl;
import eu.domibus.core.jms.multitenancy.MessageListenerContainerConfiguration;
import eu.domibus.core.message.UserMessagePriorityConfiguration;
import eu.domibus.core.message.UserMessagePriorityService;
import eu.domibus.core.message.pull.PullReceiptListener;
import eu.domibus.core.message.pull.PullRequestSender;
import eu.domibus.core.message.retention.RetentionListener;
import eu.domibus.core.message.splitandjoin.SplitAndJoinListener;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.messaging.PluginMessageListenerContainer;
import eu.domibus.plugin.EnableAware;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.MessageConsumer;
import jakarta.jms.MessageListener;
import jakarta.jms.Queue;
import jakarta.jms.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Scope;
import org.springframework.jms.listener.DefaultMessageListenerContainer;
import org.springframework.jms.support.destination.DynamicDestinationResolver;
import org.springframework.jms.support.destination.JndiDestinationResolver;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.common.TaskExecutorConstants.DOMIBUS_TASK_EXECUTOR_BEAN_NAME;
import static eu.domibus.core.jms.multitenancy.MessageListenerContainerConfiguration.*;
import static eu.domibus.jms.spi.InternalJMSConstants.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Exercises Spring initialization separately from the prototype owner's lifecycle. */
public class MessageListenerContainerInitializerTest {
    private static final Domain ALPHA = new Domain("alpha", "Alpha");
    private static final Domain BETA = new Domain("beta", "Beta");
    private static final String PRIORITY = "test.priority.concurrency";
    private final UserMessagePriorityService priorities = mock(UserMessagePriorityService.class);
    private final DomainMessageListenerContainerFactory factory = mock(DomainMessageListenerContainerFactory.class);
    private final MessageListenerContainerInitializer initializer = new MessageListenerContainerInitializer(
            mock(AnnotationConfigApplicationContext.class), factory, mock(DomibusPropertyProvider.class),
            mock(DomainService.class), mock(DomibusCoreMapper.class), priorities,
            mock(BackendConnectorService.class), mock(BackendConnectorProvider.class));

    @Test
    public void createSendMessageListenerContainers() {
        var specific = mock(DomainMessageListenerContainerImpl.class);
        var fallback = mock(DomainMessageListenerContainerImpl.class);
        when(priorities.getConfiguredRulesWithConcurrency(ALPHA)).thenReturn(
                List.of(new UserMessagePriorityConfiguration("rule1", 4, PRIORITY)));
        when(factory.createSendMessageListenerContainer(ALPHA, "JMSPriority=4", PRIORITY)).thenReturn(specific);
        when(factory.createSendMessageListenerContainer(ALPHA, "(JMSPriority is null or (JMSPriority<>4) )",
                DOMIBUS_DISPATCHER_CONCURENCY)).thenReturn(fallback);
        initializer.createSendMessageListenerContainers(ALPHA);
        verify(factory).createSendMessageListenerContainer(ALPHA, "JMSPriority=4", PRIORITY);
        verify(factory).createSendMessageListenerContainer(ALPHA, "(JMSPriority is null or (JMSPriority<>4) )",
                DOMIBUS_DISPATCHER_CONCURENCY);
        verify(specific).start();
        verify(fallback).start();
        assertEquals(List.of(specific, fallback), initializer.instances);
    }

    @Test
    public void getSelectorForPriority() {
        assertEquals("JMSPriority=5", initializer.getSelectorForPriority(5));
    }

    @Test
    public void getSelectorForDefaultDispatcher() {
        assertEquals("(JMSPriority is null or (JMSPriority<>1 and JMSPriority<>3) )",
                initializer.getSelectorForDefaultDispatcher(List.of(1, 3)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"defaults", "2-3"})
    void springInitializesOnceAndOwnerRetiresEveryPrototype(String range) throws Exception {
        try (Fixture fixture = new Fixture(range)) {
            fixture.owner.initialize();
            List<DefaultMessageListenerContainer> alpha = List.copyOf(fixture.all);
            fixture.owner.onDomainAdded(BETA);
            List<DefaultMessageListenerContainer> beta = List.copyOf(fixture.all.subList(alpha.size(), fixture.all.size()));
            assertEquals(10, alpha.size());
            assertEquals(11, beta.size());
            fixture.assertLive(fixture.all);
            fixture.owner.onDomainRemoved(BETA);
            fixture.assertRetired(beta);
            fixture.assertLive(alpha);
            int boundary = fixture.all.size();
            fixture.owner.onDomainAdded(BETA);
            List<DefaultMessageListenerContainer> replacement = List.copyOf(fixture.all.subList(boundary, fixture.all.size()));
            assertEquals(beta.size(), replacement.size());
            replacement.forEach(c -> assertFalse(beta.contains(c), "fresh domain prototype"));
            fixture.assertLive(replacement);
            var plugin = alpha.stream().filter(c -> c.getDestination() == fixture.pluginQueue).findFirst().orElseThrow();
            fixture.owner.destroyMessageListenersForPlugin("testPlugin", ALPHA);
            fixture.assertRetired(List.of(plugin));
            fixture.assertLive(alpha.stream().filter(c -> c != plugin).toList());
            fixture.owner.createMessageListenersForPlugin("testPlugin", ALPHA);
            assertNotSame(plugin, fixture.all.get(fixture.all.size() - 1));
            fixture.assertLive(List.of(fixture.all.get(fixture.all.size() - 1)));
            fixture.context.close();
            fixture.assertRetired(fixture.all);
            assertAll("all Spring callback boundaries", fixture.observations.stream().map(o -> () -> fixture.assertInitialized(o)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "invalid", "17"})
    void pullUsesItsOwnConcurrencyAndTimeout(String timeout) throws Exception {
        try (Fixture fixture = new Fixture("2-3")) {
            fixture.values.setProperty(DOMIBUS_PULL_QUEUE_CONCURENCY, "2-3");
            fixture.values.setProperty(DOMIBUS_PULL_RECEIPT_QUEUE_CONCURRENCY, "4-6");
            if (!timeout.equals("absent")) fixture.values.setProperty("domibus.pull.queue.timeout", timeout);
            fixture.values.setProperty("domibus.pull.receipt.queue.timeout", "29");
            var pullMessageContainer = (DefaultMessageListenerContainer) fixture.context.getBean(PULL_MESSAGE_CONTAINER, ALPHA);
            var pullReceiptContainer = (DefaultMessageListenerContainer) fixture.context.getBean(PULL_RECEIPT_CONTAINER, ALPHA);
            assertAll("independent pull property routing",
                    () -> assertEquals(2, pullMessageContainer.getConcurrentConsumers()),
                    () -> assertEquals(3, pullMessageContainer.getMaxConcurrentConsumers()),
                    () -> assertEquals(timeout.equals("17") ? 17 : -1, configuredTimeout(pullMessageContainer)),
                    () -> assertEquals(4, pullReceiptContainer.getConcurrentConsumers()),
                    () -> assertEquals(6, pullReceiptContainer.getMaxConcurrentConsumers()),
                    () -> assertEquals(29, configuredTimeout(pullReceiptContainer)));
        }
    }

    private static int configuredTimeout(DefaultMessageListenerContainer container) {
        var definition = (TransactionDefinition) ReflectionTestUtils.getField(container, "transactionDefinition");
        assertNotNull(definition, "Spring's configured transaction definition");
        return definition.getTimeout();
    }

    private record Spec(String key, Queue queue, Object listener, boolean specialized) { }
    private record Snapshot(int scheduled, boolean running, int min, int max, String selector,
                            boolean transacted, int ack, List<Object> wiring) {
        static Snapshot of(DefaultMessageListenerContainer container) {
            return new Snapshot(container.getScheduledConsumerCount(), container.isRunning(), container.getConcurrentConsumers(),
                    container.getMaxConcurrentConsumers(), container.getMessageSelector(), container.isSessionTransacted(),
                    container.getSessionAcknowledgeMode(), Arrays.asList(container.getDestination(), container.getMessageListener(),
                    container.getConnectionFactory(), ReflectionTestUtils.getField(container, "taskExecutor"),
                    container.getDestinationResolver(), ReflectionTestUtils.getField(container, "errorHandler")));
        }
    }
    private record Observation(String name, DefaultMessageListenerContainer bean, Snapshot before, Snapshot after) { }
    private record Resource(DefaultMessageListenerContainer owner, Connection connection, Session session,
                            MessageConsumer consumer) { }

    private static class Fixture implements AutoCloseable {
        final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        final ConnectionFactory connections = mock(ConnectionFactory.class);
        final Queue pluginQueue = mock(Queue.class);
        final Properties values = new Properties();
        final Map<String, Spec> specs = new LinkedHashMap<>();
        final List<DefaultMessageListenerContainer> all = new CopyOnWriteArrayList<>();
        final List<Observation> observations = new ArrayList<>();
        final List<Resource> resources = new CopyOnWriteArrayList<>();
        final MessageErrorHandler errorHandler = mock(MessageErrorHandler.class);
        final JndiDestinationResolver resolver;
        final MessageListenerContainerInitializer owner;

        Fixture(String range) throws Exception {
            try (var input = getClass().getResourceAsStream("/config/domibus-default.properties")) {
                assertNotNull(input, "shipped default properties");
                values.load(input);
            }
            resolver = range.equals("defaults") ? null : new JndiDestinationResolver();
            executor.setCorePoolSize(128);
            executor.setDaemon(true);
            executor.initialize();
            try {
                configureJms();
                var properties = mock(DomibusPropertyProvider.class);
                when(properties.getProperty(any(Domain.class), anyString())).thenAnswer(i -> values.getProperty(i.getArgument(1)));
                when(properties.containsPropertyKey(anyString())).thenAnswer(i -> values.containsKey(i.getArgument(0)));
                bind(DomibusJMSConstants.DOMIBUS_JMS_CONNECTION_FACTORY, connections);
                bind(DOMIBUS_TASK_EXECUTOR_BEAN_NAME, executor);
                bind("domibusPropertyProvider", properties);
                bind("messageErrorHandler", errorHandler);
                if (resolver != null) bind("internalDestinationResolver", resolver);
                var sender = collaborator("messageSenderListener", MessageSenderListener.class);
                spec(DISPATCH_CONTAINER, DOMIBUS_DISPATCHER_CONCURENCY, SEND_MESSAGE_QUEUE, sender, true);
                spec(SEND_LARGE_MESSAGE_CONTAINER, DOMIBUS_DISPATCHER_LARGE_FILES_CONCURRENCY, SEND_LARGE_MESSAGE_QUEUE, sender, true);
                spec(SPLIT_AND_JOIN_CONTAINER, DOMIBUS_DISPATCHER_SPLIT_AND_JOIN_CONCURRENCY, SPLIT_AND_JOIN_QUEUE,
                        collaborator("splitAndJoinListener", SplitAndJoinListener.class), false);
                spec(PULL_RECEIPT_CONTAINER, DOMIBUS_PULL_RECEIPT_QUEUE_CONCURRENCY, SEND_PULL_RECEIPT_QUEUE,
                        collaborator("pullReceiptListener", PullReceiptListener.class), false);
                spec(RETENTION_CONTAINER, DOMIBUS_RETENTION_JMS_CONCURRENCY, RETENTION_MESSAGE_QUEUE,
                        collaborator("retentionListener", RetentionListener.class), false);
                spec(EARCHIVE_CONTAINER, DOMIBUS_EARCHIVE_QUEUE_CONCURRENCY, EARCHIVE_QUEUE,
                        collaborator("eArchiveListener", EArchiveListener.class), true);
                spec(EARCHIVE_NOTIF_CONTAINER, DOMIBUS_EARCHIVE_NOTIFICATION_QUEUE_CONCURRENCY, EARCHIVE_NOTIFICATION_QUEUE,
                        collaborator("eArchiveNotificationListener", EArchiveNotificationListener.class), false);
                spec(EARCHIVE_NOTIF_DLQ_CONTAINER, DOMIBUS_EARCHIVE_NOTIFICATION_DLQ_CONCURRENCY, EARCHIVE_NOTIFICATION_DLQ,
                        collaborator("eArchiveNotificationDlqListener", EArchiveNotificationDlqListener.class), false);
                collaborator("pullMessageListener", PullRequestSender.class);
                spec(PULL_MESSAGE_CONTAINER, DOMIBUS_PULL_QUEUE_CONCURENCY, PULL_MESSAGE_QUEUE, null, false);
                if (!range.equals("defaults")) specs.values().forEach(s -> values.setProperty(s.key, range));
                values.setProperty(PRIORITY, "2-3");
                var domains = mock(DomainService.class);
                when(domains.getDomains()).thenReturn(List.of(ALPHA));
                var mapper = mock(DomibusCoreMapper.class);
                when(mapper.domainToDomainDTO(any())).thenAnswer(i -> {
                    Domain d = i.getArgument(0);
                    return new DomainDTO(d.getCode(), d.getName());
                });
                var priorities = mock(UserMessagePriorityService.class);
                when(priorities.getConfiguredRulesWithConcurrency(BETA)).thenReturn(
                        List.of(new UserMessagePriorityConfiguration("test", 7, PRIORITY)));
                var front = mock(PluginMessageListenerContainer.class);
                when(front.createMessageListenerContainer(any())).thenAnswer(i -> context.getBean("testPluginContainer", i.<DomainDTO>getArgument(0)));
                bind("testPluginFront", front);
                var backend = mock(EnableAware.class);
                when(backend.getName()).thenReturn("testPlugin");
                when(backend.getMessageListenerContainerFactory()).thenReturn(front);
                var provider = mock(BackendConnectorProvider.class);
                when(provider.getEnableAwares()).thenReturn(List.of(backend));
                when(provider.getEnableAware("testPlugin")).thenReturn(backend);
                context.registerBean(FakePluginConfiguration.class, () -> new FakePluginConfiguration(this));
                context.register(MessageListenerContainerConfiguration.class, DomainMessageListenerContainerFactoryImpl.class);
                context.registerBean(MessageListenerContainerInitializer.class, () -> new MessageListenerContainerInitializer(
                        context, context.getBean(DomainMessageListenerContainerFactoryImpl.class), properties, domains,
                        mapper, priorities, mock(BackendConnectorService.class), provider));
                var before = new IdentityHashMap<Object, Snapshot>();
                context.getBeanFactory().addBeanPostProcessor(new BeanPostProcessor() {
                    public Object postProcessBeforeInitialization(Object bean, String name) {
                        if (bean instanceof DefaultMessageListenerContainer c) before.put(c, Snapshot.of(c));
                        return bean;
                    }
                    public Object postProcessAfterInitialization(Object bean, String name) {
                        if (bean instanceof DefaultMessageListenerContainer c) {
                            all.add(c);
                            observations.add(new Observation(name, c, before.get(c), Snapshot.of(c)));
                        }
                        return bean;
                    }
                });
                context.refresh();
                owner = context.getBean(MessageListenerContainerInitializer.class);
            } catch (Exception | AssertionError e) {
                close();
                throw e;
            }
        }

        private void bind(String name, Object bean) { context.getBeanFactory().registerSingleton(name, bean); }
        private <T> T collaborator(String name, Class<T> type) {
            T bean = mock(type);
            bind(name, bean);
            return bean;
        }
        private void spec(String name, String key, String queueName, Object listener, boolean specialized) {
            specs.put(name, new Spec(key, collaborator(queueName, Queue.class), listener, specialized));
        }

        private void configureJms() throws Exception {
            when(connections.createConnection()).thenAnswer(i -> {
                Connection connection = mock(Connection.class);
                when(connection.createSession(anyBoolean(), anyInt())).thenAnswer(call -> {
                    assertEquals(true, call.getArgument(0));
                    assertEquals(Session.SESSION_TRANSACTED, (int) call.getArgument(1));
                    Session session = mock(Session.class);
                    when(session.createConsumer(any(), anyString())).thenAnswer(create -> {
                        var container = all.stream().filter(c -> c.isActive() && c.getDestination() == create.getArgument(0)
                                && c.getMessageSelector().equals(create.getArgument(1))).findFirst().orElseThrow();
                        MessageConsumer consumer = mock(MessageConsumer.class);
                        when(consumer.receive(anyLong())).thenAnswer(receive -> { Thread.sleep(20); return null; });
                        resources.add(new Resource(container, connection, session, consumer));
                        return consumer;
                    });
                    return session;
                });
                return connection;
            });
        }

        void assertLive(List<DefaultMessageListenerContainer> containers) throws Exception {
            await(() -> containers.stream().allMatch(c -> resources.stream().filter(r -> r.owner == c).count()
                    == c.getScheduledConsumerCount()));
            containers.forEach(c -> { assertTrue(c.isActive()); assertTrue(c.isRunning()); });
        }
        void assertRetired(List<DefaultMessageListenerContainer> containers) throws Exception {
            await(() -> containers.stream().allMatch(c -> !c.isActive() && !c.isRunning() && c.getScheduledConsumerCount() == 0));
            var retired = resources.stream().filter(r -> containers.contains(r.owner)).toList();
            for (Resource resource : retired) {
                verify(resource.consumer).close();
                verify(resource.session).close();
            }
            for (Connection c : retired.stream().map(Resource::connection).distinct().toList()) verify(c).close();
        }

        void assertInitialized(Observation observation) {
            Spec spec = specs.get(observation.name);
            String key = observation.before.selector.contains("AND JMSPriority=7") ? PRIORITY : spec == null ? PRIORITY : spec.key;
            String[] limits = values.getProperty(key).split("-");
            int min = Integer.parseInt(limits[0]);
            int max = Integer.parseInt(limits[limits.length - 1]);
            assertAll(observation.name + " " + observation.before.selector,
                    () -> assertEquals(0, observation.before.scheduled, "scheduled before Spring"),
                    () -> assertEquals(min, observation.after.scheduled, "scheduled after Spring"),
                    () -> assertFalse(observation.before.running), () -> assertFalse(observation.after.running),
                    () -> assertEquals(min, observation.before.min), () -> assertEquals(max, observation.before.max),
                    () -> assertEquals(observation.before.min, observation.after.min), () -> assertEquals(observation.before.max, observation.after.max),
                    () -> assertEquals(observation.before.selector, observation.after.selector),
                    () -> assertTrue(observation.before.transacted && observation.after.transacted),
                    () -> assertEquals(Session.SESSION_TRANSACTED, observation.before.ack),
                    () -> assertEquals(observation.before.ack, observation.after.ack),
                    () -> {
                        for (int i = 0; i < observation.before.wiring.size(); i++) assertSame(observation.before.wiring.get(i), observation.after.wiring.get(i));
                        assertSame(connections, observation.before.wiring.get(2));
                        assertSame(executor, observation.before.wiring.get(3));
                        if (spec == null) return;
                        assertSame(spec.queue, observation.before.wiring.get(0));
                        if (spec.listener != null) assertSame(spec.listener, observation.before.wiring.get(1));
                        else assertInstanceOf(MessageListener.class, observation.before.wiring.get(1));
                        if (observation.name.equals(PULL_MESSAGE_CONTAINER) && resolver != null) assertSame(resolver, observation.before.wiring.get(4));
                        else assertInstanceOf(DynamicDestinationResolver.class, observation.before.wiring.get(4));
                        if (spec.specialized) assertSame(errorHandler, observation.before.wiring.get(5));
                        else { assertNotNull(observation.before.wiring.get(5)); assertNotSame(errorHandler, observation.before.wiring.get(5)); }
                        String selector = "DOMAIN='" + ((DomainMessageListenerContainerImpl) observation.bean).getDomain().getCode() + "'";
                        if (observation.name.equals(DISPATCH_CONTAINER) && selector.contains("beta")) selector += key.equals(PRIORITY)
                                ? " AND JMSPriority=7" : " AND (JMSPriority is null or (JMSPriority<>7) )";
                        assertEquals(selector, observation.before.selector);
                    });
        }

        public void close() {
            try { context.close(); }
            finally {
                try { all.forEach(DefaultMessageListenerContainer::shutdown); }
                finally { executor.shutdown(); }
            }
        }
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(20);
        assertTrue(condition.getAsBoolean(), "lifecycle condition within five seconds");
    }

    static class FakePluginConfiguration {
        private final Fixture fixture;
        FakePluginConfiguration(Fixture fixture) { this.fixture = fixture; }
        @Bean
        @Scope("prototype")
        DefaultMessageListenerContainer testPluginContainer(DomainDTO domain) {
            var container = new DefaultMessageListenerContainer();
            container.setConnectionFactory(fixture.connections);
            container.setDestination(fixture.pluginQueue);
            container.setMessageListener(mock(MessageListener.class));
            container.setMessageSelector("DOMAIN='" + domain.getCode() + "'");
            container.setConcurrency("2-3");
            container.setSessionTransacted(true);
            container.setSessionAcknowledgeMode(Session.SESSION_TRANSACTED);
            container.setTaskExecutor(fixture.executor);
            return container;
        }
    }
}
