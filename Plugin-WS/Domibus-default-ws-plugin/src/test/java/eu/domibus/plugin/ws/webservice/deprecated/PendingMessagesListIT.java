package eu.domibus.plugin.ws.webservice.deprecated;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.common.DeliverMessageEvent;
import eu.domibus.common.MSHRole;
import eu.domibus.common.NotificationType;
import eu.domibus.core.plugin.notification.PluginAsyncNotificationListener;
import eu.domibus.core.plugin.notification.PluginEventNotifierProvider;
import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.plugin.notification.AsyncNotificationConfiguration;
import eu.domibus.plugin.notification.PluginAsyncNotificationConfiguration;
import eu.domibus.plugin.webService.generated.ListPendingMessagesResponse;
import eu.domibus.plugin.ws.AbstractWSPluginTestIT;
import eu.domibus.plugin.ws.connector.WSPluginImpl;
import org.apache.activemq.command.ActiveMQQueue;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.tuple.Pair.of;

/**
 * This JUNIT implements the Test cases List Pending Messages-01 and List Pending Messages-02.
 *
 * @author martifp
 * @deprecated to be removed when deprecated endpoint /backend is removed
 */
@Deprecated
public class PendingMessagesListIT extends AbstractWSPluginTestIT {

    @Autowired
    private AuthUtils authUtils;
    @Autowired
    private DomainContextProvider domainContextProvider;
    @Autowired
    private PluginEventNotifierProvider pluginEventNotifierProvider;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private WSPluginImpl wSPluginImpl;

    @Test
    public void testListPendingMessagesOk() throws JsonProcessingException {
        Random random = new Random();
        List<Pair<Long, String>> messages = new ArrayList<>();
        messages.add(Pair.of(random.nextLong(), UUID.randomUUID() + "@domibus.eu"));
        messages.add(Pair.of(random.nextLong(), UUID.randomUUID() + "@domibus.eu"));
        messages.add(Pair.of(random.nextLong(), UUID.randomUUID() + "@domibus.eu"));

        PluginAsyncNotificationListener pluginAsyncNotificationListener = new PluginAsyncNotificationListener(domainContextProvider, new PluginAsyncNotificationConfiguration(wSPluginImpl, new ActiveMQQueue("TEST")), pluginEventNotifierProvider, authUtils, objectMapper);
        for (Pair<Long, String> message : messages) {
            DeliverMessageEvent value = new DeliverMessageEvent(message.getRight());
            objectMapper.writeValueAsString(value);
            pluginAsyncNotificationListener.doOnMessage(itTestsService.getActiveMQTextMessage(
                    of(AsyncNotificationConfiguration.BODY, objectMapper.writeValueAsString(new DeliverMessageEvent(message.getRight()))),
                    of(AsyncNotificationConfiguration.EVENT_CLASS, value.getClass().getName()),
                    of(MessageConstants.MESSAGE_ID, message.getRight()),
                    of(MessageConstants.MESSAGE_ENTITY_ID, message.getLeft() + ""),
                    of(MessageConstants.MSH_ROLE, MSHRole.RECEIVING.name()),
                    of(MessageConstants.NOTIFICATION_TYPE, NotificationType.MESSAGE_RECEIVED.name()),
                    of(MessageConstants.DOMAIN, DomainDTO.DEFAULT_DOMAIN.getCode())));
        }

        String request = "<listPendingMessagesRequest></listPendingMessagesRequest>";
        ListPendingMessagesResponse response = backendWebService.listPendingMessages(request);

        // Verifies the response
        Assertions.assertNotNull(response);
        Assertions.assertFalse(response.getMessageID().isEmpty());
        Assertions.assertTrue(response.getMessageID().containsAll(messages.stream().map(Pair::getRight).collect(Collectors.toList())));

        for (Pair<Long, String> message : messages) {
            wsMessageLogDao.deleteByMessageId(message.getRight());
        }
    }

    @Test
    public void testListPendingMessagesNOk() {

        String request = "<listPendingMessagesRequest>1</listPendingMessagesRequest>";
        ListPendingMessagesResponse response = backendWebService.listPendingMessages(request);

        // Verifies the response
        Assertions.assertNotNull(response);
        Assertions.assertTrue(response.getMessageID().isEmpty());
    }

}
