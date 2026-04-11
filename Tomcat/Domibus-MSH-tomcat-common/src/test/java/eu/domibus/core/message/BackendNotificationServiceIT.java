package eu.domibus.core.message;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.model.*;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.*;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Reliability;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.receiver.FaultInHandler;
import eu.domibus.core.ebms3.sender.MessageSenderErrorHandler;
import eu.domibus.core.ebms3.sender.ResponseHandler;
import eu.domibus.core.ebms3.sender.ResponseResult;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.dictionary.NotificationStatusDao;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.util.MessageUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessagingProcessingException;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.plugin.notification.PluginAsyncNotificationConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.xml.sax.SAXException;

import jakarta.jms.Queue;
import javax.xml.parsers.ParserConfigurationException;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.WebServiceException;
import java.io.IOException;
import java.util.*;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_RECEIVER_CERTIFICATE_VALIDATION_ONSENDING;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SENDER_CERTIFICATE_VALIDATION_ONSENDING;
import static eu.domibus.messaging.MessageConstants.*;
import static org.junit.jupiter.api.Assertions.*;

public class BackendNotificationServiceIT extends DeleteMessageAbstractIT {

    @Autowired
    MessageUtil messageUtil;

    @Autowired
    PluginAsyncNotificationConfiguration pluginAsyncNotificationConfiguration;

    @Autowired
    Queue notifyBackendWebServiceQueue;

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    protected MSHDispatcher mshDispatcher;

    @Autowired
    protected ReliabilityChecker reliabilityChecker;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    NotificationStatusDao notificationStatusDao;

    @Autowired
    protected MessageSenderErrorHandler messageSenderErrorHandler;

    @Autowired
    protected FaultInHandler faultInHandler;

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(BackendNotificationServiceIT.class);

    String messageId, filename;

    @BeforeEach
    public void before() throws XmlProcessingException, IOException {
        filename = "SOAPMessage2.xml";
        messageId = UUID.randomUUID() + "@domibus.eu";
        uploadPMode();

        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString()))
                .thenReturn(backendConnectorMock);
    }

    @AfterEach
    public void after() {
        backendConnectorMock.clear();
        Mockito.reset(pluginAsyncNotificationConfiguration);
        List<MessageLogInfo> list = userMessageLogDao.findAllInfoPaged(0, 100, "ID_PK", true, new HashMap<>(), Collections.emptyList());
        if (!list.isEmpty()) {
            list.forEach(el -> {
                UserMessageLog res = userMessageLogDao.findByMessageId(el.getMessageId(), el.getMshRole());
                userMessageLogDao.deleteMessageLogs(List.of(res.getEntityId()));
            });
        }
    }

    @Test
    public void testNotifyMessageReceivedSync() throws SOAPException, IOException, ParserConfigurationException, SAXException, EbMS3Exception {
        final SOAPMessage soapResponse = itTestsService.receiveMessage(filename, messageId);

        final Ebms3Messaging ebms3Messaging = messageUtil.getMessagingWithDom(soapResponse);
        assertNotNull(ebms3Messaging);

        assertEquals(backendConnectorMock.getDeliverMessageEvent().getMessageId(), messageId);
    }

    @Test
    public void testValidateAndNotifyAsync() throws SOAPException, IOException, ParserConfigurationException, SAXException, EbMS3Exception {

        Mockito.when(pluginAsyncNotificationConfiguration.getBackendConnector()).thenReturn(backendConnectorMock);
        Mockito.when(pluginAsyncNotificationConfiguration.getBackendNotificationQueue()).thenReturn(notifyBackendWebServiceQueue);

        final SOAPMessage soapResponse = itTestsService.receiveMessage(filename, messageId);

        domibusConditionUtil.waitUntilMessageHasStatus(messageId, MSHRole.SENDING, MessageStatus.NOT_FOUND);

        final Ebms3Messaging ebms3Messaging = messageUtil.getMessagingWithDom(soapResponse);
        assertNotNull(ebms3Messaging);
    }

    @Test
    void testValidateAndNotifyReceivedFailure() {
        filename = "InvalidBodyloadCidSOAPMessage.xml";
        Assertions.assertThrows(WebServiceException.class, () -> itTestsService.receiveMessage(filename, messageId));
    }

    @Test
    public void testNotifyMessageDeleted() throws MessagingProcessingException {
        String messageId = itTestsService.sendMessageWithStatus(MessageStatus.ACKNOWLEDGED);

        itTestsService.deleteAllMessages(messageId);

        MessageDeletedBatchEvent messageDeletedBatchEvent = backendConnectorMock.getMessageDeletedBatchEvent();
        assertEquals(1, messageDeletedBatchEvent.getMessageDeletedEvents().size());
        MessageDeletedEvent singleMessageDeletedEvent = messageDeletedBatchEvent.getMessageDeletedEvents().get(0);
        assertEquals(singleMessageDeletedEvent.getMessageId(), messageId);
        assertNotNull(singleMessageDeletedEvent.getMessageEntityId());

        assertNotNull(singleMessageDeletedEvent.getProps().get(ORIGINAL_SENDER));
        assertNotNull(singleMessageDeletedEvent.getProps().get(FINAL_RECIPIENT));

        Assertions.assertNull(userMessageDao.findByMessageId(messageId));
        Assertions.assertNull(userMessageLogDao.findByMessageId(messageId, MSHRole.SENDING));


    }

    @Test
    public void testNotifyOfSendSuccess() throws MessagingProcessingException, EbMS3Exception {
        domibusPropertyProvider.setProperty(DOMIBUS_RECEIVER_CERTIFICATE_VALIDATION_ONSENDING, "false");
        domibusPropertyProvider.setProperty(DOMIBUS_SENDER_CERTIFICATE_VALIDATION_ONSENDING, "false");

        Mockito.when(mshDispatcher.dispatch(Mockito.any(SOAPMessage.class), Mockito.any(String.class), Mockito.any(Boolean.class), Mockito.any(SecurityProfileConfiguration.class), Mockito.any(LegConfiguration.class), Mockito.any(String.class)))
                .thenReturn(Mockito.mock(SOAPMessage.class));

        ResponseResult responseResult = Mockito.mock(ResponseResult.class);
        Mockito.when(responseResult.getResponseStatus()).thenReturn(ResponseHandler.ResponseStatus.OK);

        Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class)))
                .thenReturn(ReliabilityChecker.CheckResult.OK);

        String messageId = itTestsService.sendMessageWithStatus(MessageStatus.SEND_ENQUEUED);

        PayloadSubmittedEvent payloadSubmittedEvent = backendConnectorMock.getPayloadSubmittedEvent();
        PayloadProcessedEvent payloadProcessedEvent = backendConnectorMock.getPayloadProcessedEvent();
        assertEquals(payloadSubmittedEvent.getMessageId(), messageId);
        assertNotNull(payloadSubmittedEvent.getMessageEntityId());
        assertEquals(payloadProcessedEvent.getMessageId(), messageId);
        assertNotNull(payloadProcessedEvent.getMessageEntityId());

        assertPropertiesPresentInEvent(payloadSubmittedEvent);
        assertPropertiesPresentInEvent(payloadProcessedEvent);

        UserMessage byMessageId = userMessageDao.findByMessageId(messageId);
        Assertions.assertNotNull(byMessageId);

        itTestsService.deleteAllMessages(messageId);
    }

    @Test
    public void testNotifyOfSendFailure() throws MessagingProcessingException, EbMS3Exception {
        domibusPropertyProvider.setProperty(DOMIBUS_RECEIVER_CERTIFICATE_VALIDATION_ONSENDING, "false");
        domibusPropertyProvider.setProperty(DOMIBUS_SENDER_CERTIFICATE_VALIDATION_ONSENDING, "false");

        Mockito.when(mshDispatcher.dispatch(Mockito.any(SOAPMessage.class), Mockito.any(String.class), Mockito.any(Boolean.class), Mockito.any(SecurityProfileConfiguration.class), Mockito.any(LegConfiguration.class), Mockito.any(String.class)))
                .thenReturn(Mockito.mock(SOAPMessage.class));

        String messageId = itTestsService.sendMessageWithStatus(MessageStatus.WAITING_FOR_RETRY);
        UserMessageLog userMessageLog = userMessageLogDao.findByMessageId(messageId, MSHRole.SENDING);
        userMessageLog.setScheduled(null);
        userMessageLog.setSendAttempts(5);
        NotificationStatusEntity entity = notificationStatusDao.findOrCreate(NotificationStatus.REQUIRED);
        userMessageLog.setNotificationStatus(entity);
        userMessageLogDao.update(userMessageLog);

        LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, messageId);
        messageSenderErrorHandler.handleError(new Exception());

        MessageSendFailedEvent messageSendFailedEvent = backendConnectorMock.getMessageSendFailedEvent();
        assertEquals(messageSendFailedEvent.getMessageId(), messageId);
        assertNotNull(messageSendFailedEvent.getMessageEntityId());

        assertPropertiesPresentInEvent(messageSendFailedEvent);

        itTestsService.deleteAllMessages(messageId);

        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ID);
    }


    @Test
    public void testEventProps_NotifyMessageReceived() throws SOAPException, IOException, ParserConfigurationException, SAXException {
        itTestsService.receiveMessage(filename, messageId);

        DeliverMessageEvent messageReceivedEvent = backendConnectorMock.getDeliverMessageEvent();
        assertEquals(messageReceivedEvent.getMessageId(), messageId);
        assertNotNull(messageReceivedEvent.getMessageEntityId());
        assertEquals(messageReceivedEvent.getProps().get(MSH_ROLE), eu.domibus.common.MSHRole.RECEIVING.name());

        assertPropertiesPresentInEvent(messageReceivedEvent);
    }

    private void assertPropertiesPresentInEvent(MessageEvent messageEvent) {
        Map<String, String> properties = messageEvent.getProps();

        assertNotNull(properties.get(CONVERSATION_ID));
        assertNotNull(properties.get(FROM_PARTY_ID));
        assertNotNull(properties.get(TO_PARTY_ID));
        assertNotNull(properties.get(ORIGINAL_SENDER));
        assertNotNull(properties.get(FINAL_RECIPIENT));
        assertNotNull(properties.get(SERVICE));
        assertNotNull(properties.get(SERVICE_TYPE));

        assertNotNull(properties.get(ACTION));
    }

}
