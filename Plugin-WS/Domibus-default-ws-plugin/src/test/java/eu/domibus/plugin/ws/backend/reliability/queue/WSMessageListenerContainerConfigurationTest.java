package eu.domibus.plugin.ws.backend.reliability.queue;

import eu.domibus.common.DomibusJMSConstants;
import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.plugin.ws.property.WSPluginPropertyManager;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Queue;
import jakarta.jms.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jms.listener.DefaultMessageListenerContainer;
import org.springframework.jms.support.destination.DynamicDestinationResolver;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static eu.domibus.plugin.ws.backend.reliability.queue.WSSendMessageListener.WS_SEND_MESSAGE_LISTENER;
import static eu.domibus.plugin.ws.property.WSPluginPropertyManager.DISPATCHER_SEND_QUEUE_CONCURRENCY;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WSMessageListenerContainerConfigurationTest {
    private record Snapshot(int scheduled, boolean running, int min, int max, String selector,
                            Object destination, Object listener, Object connectionFactory, boolean transacted,
                            int ack, Object resolver, Object errorHandler) {
        static Snapshot of(DefaultMessageListenerContainer c) {
            return new Snapshot(c.getScheduledConsumerCount(), c.isRunning(), c.getConcurrentConsumers(),
                    c.getMaxConcurrentConsumers(), c.getMessageSelector(), c.getDestination(), c.getMessageListener(),
                    c.getConnectionFactory(), c.isSessionTransacted(), c.getSessionAcknowledgeMode(),
                    c.getDestinationResolver(), ReflectionTestUtils.getField(c, "errorHandler"));
        }
    }
    private record Observation(DefaultMessageListenerContainer bean, Snapshot before, Snapshot after) { }
    private record Resource(DefaultMessageListenerContainer owner, Connection connection, Session session,
                            MessageConsumer consumer) { }

    @Test
    void defaultRangeLifecycle() throws Exception {
        springOwnsInitializationAndCallerOwnsPrototypeDisposal("defaults");
    }

    @Test
    void configuredRangeLifecycle() throws Exception {
        springOwnsInitializationAndCallerOwnsPrototypeDisposal("2-3");
    }

    private void springOwnsInitializationAndCallerOwnsPrototypeDisposal(String range) throws Exception {
        Properties defaults = new Properties();
        try (var input = getClass().getResourceAsStream("/config/ws-plugin-default.properties")) {
            assertNotNull(input);
            defaults.load(input);
        }
        String concurrency = range.equals("defaults") ? defaults.getProperty(DISPATCHER_SEND_QUEUE_CONCURRENCY) : range;
        assertEquals(range.equals("defaults") ? "5-20" : "2-3", concurrency);
        String[] limits = concurrency.split("-");
        int min = Integer.parseInt(limits[0]), max = Integer.parseInt(limits[1]);
        var resources = new CopyOnWriteArrayList<Resource>();
        var all = new CopyOnWriteArrayList<DefaultMessageListenerContainer>();
        var observations = new ArrayList<Observation>();
        Map<DefaultMessageListenerContainer, String> selectors = new IdentityHashMap<>();
        var connectionFactory = mock(ConnectionFactory.class);
        var queue = mock(Queue.class);
        var listener = mock(WSSendMessageListener.class);
        var properties = mock(WSPluginPropertyManager.class);
        when(properties.getKnownPropertyValue(anyString(), eq(DISPATCHER_SEND_QUEUE_CONCURRENCY))).thenReturn(concurrency);
        when(connectionFactory.createConnection()).thenAnswer(i -> {
            Connection connection = mock(Connection.class);
            when(connection.createSession(anyBoolean(), anyInt())).thenAnswer(call -> {
                assertEquals(true, call.getArgument(0));
                assertEquals(Session.SESSION_TRANSACTED, (int) call.getArgument(1));
                Session session = mock(Session.class);
                when(session.createConsumer(eq(queue), anyString())).thenAnswer(create -> {
                    var owner = all.stream().filter(c -> c.isActive() && c.getMessageSelector().equals(create.getArgument(1)))
                            .findFirst().orElseThrow();
                    MessageConsumer consumer = mock(MessageConsumer.class);
                    when(consumer.receive(anyLong())).thenAnswer(receive -> { Thread.sleep(20); return null; });
                    resources.add(new Resource(owner, connection, session, consumer));
                    return consumer;
                });
                return session;
            });
            return connection;
        });
        try (var context = new AnnotationConfigApplicationContext()) {
            var beans = context.getBeanFactory();
            beans.registerSingleton(DomibusJMSConstants.DOMIBUS_JMS_CONNECTION_FACTORY, connectionFactory);
            beans.registerSingleton("wsPluginSendQueue", queue);
            beans.registerSingleton(WS_SEND_MESSAGE_LISTENER, listener);
            beans.registerSingleton("wsPluginPropertyManager", properties);
            var before = new IdentityHashMap<Object, Snapshot>();
            beans.addBeanPostProcessor(new BeanPostProcessor() {
                public Object postProcessBeforeInitialization(Object bean, String name) {
                    if (bean instanceof DefaultMessageListenerContainer c) before.put(c, Snapshot.of(c));
                    return bean;
                }
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof DefaultMessageListenerContainer c) {
                        all.add(c);
                        observations.add(new Observation(c, before.get(c), Snapshot.of(c)));
                    }
                    return bean;
                }
            });
            context.register(WSMessageListenerContainerConfiguration.class, WSSendMessageListenerContainer.class);
            context.refresh();
            var front = context.getBean(WSSendMessageListenerContainer.class);
            var alphaDomain = new DomainDTO("alpha", "Alpha");
            var betaDomain = new DomainDTO("beta", "Beta");
            var alpha = front.createMessageListenerContainer(alphaDomain);
            var beta = front.createMessageListenerContainer(betaDomain);
            selectors.put(alpha, "DOMAIN='alpha'");
            selectors.put(beta, "DOMAIN='beta'");
            assertNotSame(alpha, beta);
            assertSame(alpha, front.instances.get(alphaDomain));
            assertSame(beta, front.instances.get(betaDomain));
            alpha.start();
            beta.start();
            live(List.of(alpha, beta), resources);
            alpha.stop();
            alpha.shutdown();
            retired(List.of(alpha), resources);
            live(List.of(beta), resources);
            var replacement = front.createMessageListenerContainer(alphaDomain);
            selectors.put(replacement, "DOMAIN='alpha'");
            assertNotSame(alpha, replacement);
            assertSame(replacement, front.instances.get(alphaDomain));
            replacement.start();
            live(List.of(replacement, beta), resources);
            replacement.stop();
            beta.stop();
            replacement.shutdown();
            beta.shutdown();
            retired(all, resources);
            assertEquals(3, observations.size());
            assertAll("every prototype callback", observations.stream().map(o -> () -> {
                assertAll(selectors.get(o.bean),
                        () -> assertEquals(0, o.before.scheduled, "before Spring"),
                        () -> assertEquals(min, o.after.scheduled, "after Spring"),
                        () -> assertFalse(o.before.running), () -> assertFalse(o.after.running),
                        () -> assertSame(o.before.resolver, o.after.resolver),
                        () -> {
                            for (Snapshot s : List.of(o.before, o.after)) {
                                assertEquals(min, s.min);
                                assertEquals(max, s.max);
                                assertEquals(selectors.get(o.bean), s.selector);
                                assertSame(queue, s.destination);
                                assertSame(listener, s.listener);
                                assertSame(connectionFactory, s.connectionFactory);
                                assertTrue(s.transacted);
                                assertEquals(Session.SESSION_TRANSACTED, s.ack);
                                assertInstanceOf(DynamicDestinationResolver.class, s.resolver);
                                assertNull(s.errorHandler);
                            }
                        });
            }));
        } finally {
            all.forEach(DefaultMessageListenerContainer::shutdown);
        }
    }

    private static void live(List<DefaultMessageListenerContainer> containers, List<Resource> resources) throws Exception {
        await(() -> containers.stream().allMatch(c -> resources.stream().filter(r -> r.owner == c).count()
                == c.getScheduledConsumerCount()));
        containers.forEach(c -> { assertTrue(c.isActive()); assertTrue(c.isRunning()); });
    }
    private static void retired(List<DefaultMessageListenerContainer> containers, List<Resource> resources) throws Exception {
        await(() -> containers.stream().allMatch(c -> !c.isActive() && !c.isRunning() && c.getScheduledConsumerCount() == 0));
        var closed = resources.stream().filter(r -> containers.contains(r.owner)).toList();
        for (Resource r : closed) {
            verify(r.consumer).close();
            verify(r.session).close();
        }
        for (Connection c : closed.stream().map(Resource::connection).distinct().toList()) verify(c).close();
    }
    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(20);
        assertTrue(condition.getAsBoolean(), "lifecycle condition within five seconds");
    }
}
