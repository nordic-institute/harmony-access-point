package eu.domibus.core.plugin.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.codahale.metrics.MetricRegistry;
import com.codahale.metrics.Timer;
import eu.domibus.api.jms.JMSManager;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.*;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.plugin.BackendConnectorService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.routing.BackendFilter;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.common.*;
import eu.domibus.core.alerts.configuration.messaging.MessagingConfigurationManager;
import eu.domibus.core.alerts.configuration.messaging.MessagingModuleConfiguration;
import eu.domibus.core.alerts.service.EventService;
import eu.domibus.core.message.*;
import eu.domibus.core.plugin.BackendConnectorHelper;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.core.plugin.delegate.BackendConnectorDelegate;
import eu.domibus.core.plugin.routing.RoutingService;
import eu.domibus.core.plugin.validation.SubmissionValidatorService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.plugin.BackendConnector;
import eu.domibus.plugin.notification.AsyncNotificationConfiguration;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;

import jakarta.jms.Queue;
import javax.management.NotificationListener;
import java.sql.Timestamp;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PLUGIN_NOTIFICATION_ACTIVE;
import static eu.domibus.common.MessageDeleteScope.*;
import static eu.domibus.common.NotificationType.*;
import static eu.domibus.messaging.MessageConstants.MESSAGE_DELETE_SCOPE;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Cosmin Baciu
 * @author Ion Perpegel
 */
@SuppressWarnings("ResultOfMethodCallIgnored")
@ExtendWith(JMockitExtension.class)
@TestMethodOrder(MethodOrderer.MethodName.class)
public class BackendNotificationServiceTest {

    public static final String FINAL_RECIPIENT = "finalRecipient";
    public static final String ORIGINAL_SENDER = "originalSender";
    public static final String MESSAGE_ID = "MessageId";
    protected static final String MESSAGE_ID_ONE = "abc";
    protected static final String MESSAGE_ID_TWO = "def";
    long entityId = 1L;
    public static final Timestamp TIMESTAMP = new Timestamp(System.currentTimeMillis());
    public static final String ORIGINAL_FILENAME = "originalFilename";
    public static final String BACKEND_NAME = "backendName";
    public static final String MIME = "mime";
    public static final String HREF = "Href";

    @Injectable
    ObjectMapper domibusJsonMapper;

    @Injectable
    SubmissionValidatorService submissionValidatorService;

    @Injectable
    JMSManager jmsManager;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    private UserMessageDao userMessageDao;

    @Injectable
    RoutingService routingService;

    @Injectable
    AsyncNotificationConfigurationService asyncNotificationConfigurationService;

    @Injectable
    UserMessageLogDao userMessageLogDao;

    @Injectable
    PluginEventNotifierProvider pluginEventNotifierProvider;

    @Injectable
    UserMessageHandlerService userMessageHandlerService;

    @Injectable
    Queue unknownReceiverQueue;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    UserMessageServiceHelper userMessageServiceHelper;

    @Injectable
    private EventService eventService;

    @Injectable
    private MessagingConfigurationManager messagingConfigurationManager;

    @Injectable
    UserMessageService userMessageService;

    @Injectable
    protected DomibusConfigurationService domibusConfigurationService;

    @Injectable
    protected DomainService domainService;

    @Injectable
    BackendConnectorProvider backendConnectorProvider;

    @Injectable
    BackendConnectorDelegate backendConnectorDelegate;

    @Injectable
    BackendConnectorHelper backendConnectorHelper;

    @Injectable
    MessagingModuleConfiguration messageCommunicationConfiguration;

    @Injectable
    protected MetricRegistry metricRegistry;

    @Injectable
    TestMessageValidator testMessageValidator;

    @Injectable
    protected BackendConnectorService backendConnectorService;

    @Injectable
    private PModeProvider pModeProvider;

    @Tested
    BackendNotificationService backendNotificationService;

    @Test
    public void testValidateAndNotify_propertyNull(@Mocked final DeliverMessageEvent messageEvent) {
        String backendName = "backendName";
        NotificationType notificationType = NotificationType.MESSAGE_RECEIVED;
        new Expectations(backendNotificationService) {{
            backendNotificationService.notify(messageEvent, backendName, notificationType, null);
        }};

        backendNotificationService.notify(messageEvent, backendName, notificationType, null);

        new Verifications() {
        };
    }


    @Test
    public void testNotifyWithNoConfiguredNotificationListener(@Mocked final BackendConnector<?, ?> backendConnector,
                                                               @Mocked DeliverMessageEvent messageEvent) {
        List<NotificationType> requiredNotifications = new ArrayList<>();
        requiredNotifications.add(NotificationType.MESSAGE_RECEIVED);
        HashMap<String, String> properties = new HashMap<>();
        long entityId = 1L;

        new Expectations(backendNotificationService) {{
            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = backendConnector;

            backendConnectorHelper.getRequiredNotificationTypeList(backendConnector);
            result = requiredNotifications;

            asyncNotificationConfigurationService.getAsyncPluginConfiguration(BACKEND_NAME);
            result = null;

            messageEvent.getMessageId();
            messageEvent.getProps();
            backendNotificationService.notifySync(messageEvent, backendConnector, NotificationType.MESSAGE_RECEIVED);
        }};

        backendNotificationService.notify(messageEvent, BACKEND_NAME, NotificationType.MESSAGE_RECEIVED, null);

        new FullVerifications() {
        };
    }


    @Test
    @Disabled
    public void notify(
            @Injectable final AsyncNotificationConfiguration notificationListener,
            @Mocked final BackendConnector<?, ?> backendConnector,
            @Mocked DeliverMessageEvent messageEvent)  {

        List<NotificationType> requiredNotifications = new ArrayList<>();
        requiredNotifications.add(NotificationType.MESSAGE_RECEIVED);
//        long entityId = 1L;
//        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = backendConnector;

            backendConnectorHelper.getRequiredNotificationTypeList(backendConnector);
            result = requiredNotifications;

            asyncNotificationConfigurationService.getAsyncPluginConfiguration(BACKEND_NAME);
            result = notificationListener;

            asyncNotificationConfigurationService.getAsyncPluginConfiguration(BACKEND_NAME);
            result = notificationListener;

            backendNotificationService.shouldNotifyAsync(notificationListener, null);
            result = true;

            backendNotificationService.notifyAsync(messageEvent, notificationListener, MSHRole.RECEIVING, NotificationType.MESSAGE_RECEIVED, null);
        }};

        backendNotificationService.notify(messageEvent, BACKEND_NAME, NotificationType.MESSAGE_RECEIVED, null);

        new FullVerifications() {
        };
    }

    @Test
    public void notifySync_propertiesNotNull(
            @Mocked final AsyncNotificationConfiguration notificationListener,
            @Mocked final BackendConnector<?, ?> backendConnector,
            @Mocked DeliverMessageEvent messageEvent) {
        List<NotificationType> requiredNotifications = new ArrayList<>();
        requiredNotifications.add(NotificationType.MESSAGE_RECEIVED);

        new Expectations(backendNotificationService) {{
            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = backendConnector;

            backendConnectorHelper.getRequiredNotificationTypeList(backendConnector);
            result = requiredNotifications;

            asyncNotificationConfigurationService.getAsyncPluginConfiguration(BACKEND_NAME);
            result = notificationListener;

            asyncNotificationConfigurationService.getAsyncPluginConfiguration(BACKEND_NAME);
            result = notificationListener;

            backendNotificationService.shouldNotifyAsync(notificationListener, null);
            result = false;

            messageEvent.getMessageId();
            messageEvent.getProps();
            backendNotificationService.notifySync(messageEvent, backendConnector, NotificationType.MESSAGE_RECEIVED);
        }};

        backendNotificationService.notify(messageEvent, BACKEND_NAME, NotificationType.MESSAGE_RECEIVED, null);

        new FullVerifications() {
        };
    }

    @Test
    public void notify_NoNotification(@Mocked final BackendConnector<?, ?> backendConnector,
                                      @Mocked DeliverMessageEvent messageEvent) {

        new Expectations(backendNotificationService) {{
            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = backendConnector;

            backendConnectorHelper.getRequiredNotificationTypeList(backendConnector);
            result = null;

            messageEvent.getMessageId();
        }};

        backendNotificationService.notify(messageEvent, BACKEND_NAME, NotificationType.MESSAGE_RECEIVED, null);

        new FullVerifications() {
        };
    }

    @Test
    public void notify_NoBackendConnector(@Mocked DeliverMessageEvent deliverMessageEvent) {

        new Expectations(backendNotificationService) {{
            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = null;
        }};

        backendNotificationService.notify(deliverMessageEvent, BACKEND_NAME, NotificationType.MESSAGE_RECEIVED, null);

        new Verifications() {
        };
    }

    @Test
    public void notify_NotificationNotMatchType(@Mocked BackendConnector<?, ?> backendConnector,
                                                @Mocked DeliverMessageEvent deliverMessageEvent) {

        List<NotificationType> requiredNotifications = new ArrayList<>();
        requiredNotifications.add(MESSAGE_STATUS_CHANGE);

        new Expectations(backendNotificationService) {{
            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = backendConnector;

            backendConnectorHelper.getRequiredNotificationTypeList(backendConnector);
            result = requiredNotifications;

            deliverMessageEvent.getMessageId();
            result = MESSAGE_ID;

        }};

        backendNotificationService.notify(deliverMessageEvent, BACKEND_NAME, NotificationType.MESSAGE_RECEIVED, null);

        new FullVerifications() {
        };
    }

    @Test
    public void testNotifyOfMessageStatusChange(@Mocked final UserMessageLog messageLog) {
        MessageStatus status = MessageStatus.ACKNOWLEDGED;

        UserMessage userMessage = new UserMessage();
        new Expectations(backendNotificationService) {{
            userMessageDao.findByEntityId(messageLog.getEntityId());
            result = userMessage;

            backendNotificationService.notifyOfMessageStatusChange(userMessage, messageLog, status, TIMESTAMP, false);
        }};

        backendNotificationService.notifyOfMessageStatusChange(messageLog, status, TIMESTAMP, false);

        new FullVerifications() {
        };
    }


    @Test
    @Disabled
    public void notifyOfMessageStatusChange_isPluginNotificationDisabled(
            @Mocked final UserMessageLog messageLog) {
        final String messageId = "1";
        final MSHRole role = MSHRole.SENDING;

        MessageStatus status = MessageStatus.ACKNOWLEDGED;
        final MessageStatus previousStatus = MessageStatus.SEND_ENQUEUED;

        UserMessage userMessage = getUserMessage(role);

        new Expectations(backendNotificationService) {{
            messageLog.getBackend();
            result = BACKEND_NAME;

            backendNotificationService.shouldNotify(userMessage, anyString);
            result = true;

            messagingConfigurationManager.getConfiguration();
            result = messageCommunicationConfiguration;
            times = 1;

            messageCommunicationConfiguration.shouldMonitorMessageStatus(status);
            result = true;
            times = 1;

            messageLog.getMessageStatus();
            result = previousStatus;
        }};

        backendNotificationService.notifyOfMessageStatusChange(userMessage, messageLog, status, TIMESTAMP, false);

        new VerificationsInOrder() {{
            eventService.enqueueMessageStatusChangedEvent(messageId, previousStatus, status, role, ProcessingType.PUSH);
            times = 1;
        }};
    }


    @Test
    @Disabled
    public void notifyOfMessageStatusChange_notFragment(@Mocked final UserMessageLog messageLog,
                                                        @Mocked final MessageStatusChangeEvent messageStatusChangeEvent) {
        final String messageId = "1";
        final String backend = "JMS";
        final MSHRole role = MSHRole.SENDING;

        MessageStatus status = MessageStatus.ACKNOWLEDGED;
        final MessageStatus previousStatus = MessageStatus.SEND_ENQUEUED;

        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            messagingConfigurationManager.getConfiguration();
            result = messageCommunicationConfiguration;
            times = 1;

            messageCommunicationConfiguration.shouldMonitorMessageStatus(status);
            result = true;
            times = 1;

            backendNotificationService.isPluginNotificationDisabled();
            result = false;
            times = 1;

            messageLog.getMessageStatus();
            result = previousStatus;

            messageLog.getMshRole().getRole();
            result = role;

            messageLog.getBackend();
            result = backend;

            backendNotificationService.getMessageStatusChangedProperties(messageLog, userMessage, status, TIMESTAMP);
            result = new HashMap<String, Object>();

            backendNotificationService.notify(messageStatusChangeEvent, anyString, NotificationType.MESSAGE_STATUS_CHANGE, null);
            times = 1;
        }};

        backendNotificationService.notifyOfMessageStatusChange(userMessage, messageLog, status, TIMESTAMP, false);

        new VerificationsInOrder() {{
            eventService.enqueueMessageStatusChangedEvent(messageId, previousStatus, status, role, ProcessingType.PUSH);
            times = 1;
        }};
    }

    @Test
    @Disabled
    public void notifyOfMessageStatusChange_fragment(@Mocked final UserMessageLog messageLog,
                                                     @Mocked final MessageStatusChangeEvent messageStatusChangeEvent) {
        final String messageId = MESSAGE_ID;
        final String backend = "JMS";
        final MSHRole role = MSHRole.SENDING;

        MessageStatus status = MessageStatus.ACKNOWLEDGED;
        final MessageStatus previousStatus = MessageStatus.SEND_ENQUEUED;
        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            messagingConfigurationManager.getConfiguration();
            result = messageCommunicationConfiguration;
            times = 1;

            messageCommunicationConfiguration.shouldMonitorMessageStatus(status);
            result = true;
            times = 1;

            backendNotificationService.isPluginNotificationDisabled();
            result = false;
            times = 1;

            messageLog.getMessageStatus();
            result = previousStatus;

            messageLog.getMshRole().getRole();
            result = role;

            messageLog.getBackend();
            result = backend;

            backendNotificationService.getMessageStatusChangedProperties(messageLog, userMessage, status, TIMESTAMP);
            result = new HashMap<String, Object>();

            backendNotificationService.notify(messageStatusChangeEvent, anyString, NotificationType.MESSAGE_FRAGMENT_STATUS_CHANGE, null);
            times = 1;
        }};

        backendNotificationService.notifyOfMessageStatusChange(userMessage, messageLog, status, TIMESTAMP, false);

        new VerificationsInOrder() {{
            eventService.enqueueMessageStatusChangedEvent(messageId, previousStatus, status, role, ProcessingType.PUSH);
            times = 1;
        }};
    }

    @Test
    public void notifyOfMessageStatusChange_SameState(@Mocked final UserMessageLog messageLog) {
        MessageStatus status = MessageStatus.ACKNOWLEDGED;
        final MessageStatus previousStatus = MessageStatus.ACKNOWLEDGED;

        UserMessage userMessage = getUserMessage(MSHRole.SENDING);

        new Expectations(backendNotificationService) {{
            messageLog.getBackend();
            result = BACKEND_NAME;

            backendNotificationService.shouldNotify(userMessage, anyString);
            result = true;

            messageLog.getMessageStatus();
            result = previousStatus;

            messageLog.getProcessingType();
            result = ProcessingType.PUSH;
        }};

        backendNotificationService.notifyOfMessageStatusChange(userMessage, messageLog, status, TIMESTAMP, false);

        new FullVerifications() {{
            eventService.enqueueMessageStatusChangedEvent(MESSAGE_ID, previousStatus, status, MSHRole.SENDING, ProcessingType.PUSH);
            times = 1;
        }};
    }


    @Test
    public void createMessageDeleteBatchEventTest() {

        String backend = "ws";
        List<MessageDeletedEvent> messageDeletedEvents = Stream
                .of(MESSAGE_ID_ONE, MESSAGE_ID_TWO)
                .map(this::getMessageDeletedEvent)
                .collect(Collectors.toList());

        new Expectations(backendNotificationService) {{
            backendConnectorHelper.getRequiredNotificationTypeList(backendConnectorProvider.getBackendConnector(backend));
        }};

        backendNotificationService.createMessageDeleteBatchEvent(backend, messageDeletedEvents);

        new FullVerifications() {
        };
    }

    private MessageDeletedEvent getMessageDeletedEvent(String s) {
        MessageDeletedEvent messageDeletedEvent = new MessageDeletedEvent();
        messageDeletedEvent.setMessageId(s);
        return messageDeletedEvent;
    }

    @Test
    public void getAllMessageIdsForBackendTest(@Mocked UserMessageLogDto uml1,
                                               @Mocked UserMessageLogDto uml2) {

        String backend = "ws";
        List<UserMessageDeletionDto> userMessageDeletionDtos = Arrays.asList(new UserMessageDeletionDto(uml1, METADATA_AND_PAYLOAD), new UserMessageDeletionDto(uml2, METADATA_AND_PAYLOAD));
        Map<String, String> props = new HashMap<>();
        props.put(FINAL_RECIPIENT, "f1");
        props.put(ORIGINAL_SENDER, "o1");

        String messageIdOne = MESSAGE_ID_ONE;
        String messageIdTwo = MESSAGE_ID_TWO;
        new Expectations(backendNotificationService) {{
            uml1.getMessageId();
            result = messageIdOne;

            uml2.getMessageId();
            result = messageIdTwo;

            uml1.getBackend();
            result = backend;

            uml2.getBackend();
            result = backend;

            uml1.getProperties();
            result = props;

            uml2.getProperties();
            result = props;

            uml1.getEntityId();
            uml2.getEntityId();

            uml1.getMshRole();
            uml2.getMshRole();
        }};

        List<MessageDeletedEvent> result =
                backendNotificationService.createMessageDeletedEventsForBackend(backend, userMessageDeletionDtos);

        assertEquals(2, result.size());
        assertEquals(messageIdOne, result.get(0).getMessageId());
        assertEquals(messageIdTwo, result.get(1).getMessageId());

        new FullVerifications() {
        };
    }

    @Test
    public void getMessageDeletedEvent(@Mocked UserMessageLogDto uml1) {

        Map<String, String> props1 = new HashMap<>();
        props1.put(FINAL_RECIPIENT, "f1");
        props1.put(ORIGINAL_SENDER, "o1");
        new Expectations(backendNotificationService) {{
            uml1.getMessageId();
            result = MESSAGE_ID_ONE;

            uml1.getProperties();
            result = props1;

            uml1.getEntityId();
            uml1.getMshRole();
        }};

        MessageDeletedEvent result =
                backendNotificationService.createMessageDeletedEvent(new UserMessageDeletionDto(uml1, METADATA_AND_PAYLOAD));

        assertEquals(MESSAGE_ID_ONE, result.getMessageId());
        assertEquals("f1", result.getProps().get(FINAL_RECIPIENT));
        assertEquals("o1", result.getProps().get(ORIGINAL_SENDER));
        assertEquals(METADATA_AND_PAYLOAD.name(), result.getProps().get(MESSAGE_DELETE_SCOPE));

        new FullVerifications() {
        };
    }

    @Test
    public void testNotifyMessageDeletedRemoveTestMessages(@Mocked UserMessageLogDto umlNormal, @Mocked UserMessageLogDto umlTest) {

        String backend = "ws";
        UserMessageDeletionDto userMessageDeletionDto = new UserMessageDeletionDto(umlNormal, ONLY_PAYLOAD);
        List<UserMessageDeletionDto> userMessageDeletionDtos = Arrays.asList(userMessageDeletionDto, new UserMessageDeletionDto(umlTest, ONLY_METADATA));
        List<UserMessageDeletionDto> userMessageDeletionDtosNoTest = Collections.singletonList(userMessageDeletionDto);

        new Expectations(backendNotificationService) {{
            umlNormal.isTestMessage();
            result = false;
            umlTest.isTestMessage();
            result = true;
            umlNormal.getBackend();
            result = backend;
            umlTest.getBackend();
            times = 0;

            backendNotificationService.createMessageDeletedEventsForBackend(backend, userMessageDeletionDtosNoTest);
            times = 1;

            backendNotificationService.createMessageDeleteBatchEvent(backend, (List<MessageDeletedEvent>) any);

        }};

        backendNotificationService.notifyMessageBatchDeleted(userMessageDeletionDtos);

        new FullVerifications() {
        };
    }

    @Test
    public void testNotifyMessage_allTestMessages(@Mocked UserMessageLogDto uml1, @Mocked UserMessageLogDto uml2) {

        String backend = "ws";
        List<UserMessageDeletionDto> userMessageLogDtos = Arrays.asList(new UserMessageDeletionDto(uml1, ONLY_METADATA), new UserMessageDeletionDto(uml2, ONLY_PAYLOAD));
        List<UserMessageDeletionDto> userMessageLogDtosNoTest = Collections.singletonList(new UserMessageDeletionDto(uml1, ONLY_METADATA));

        new Expectations(backendNotificationService) {{
            uml1.isTestMessage();
            result = true;
            uml2.isTestMessage();
            result = true;

            backendNotificationService.createMessageDeletedEventsForBackend(backend, userMessageLogDtosNoTest);
            times = 0;

            backendNotificationService.createMessageDeleteBatchEvent(backend, (List<MessageDeletedEvent>) any);
            times = 0;

        }};

        backendNotificationService.notifyMessageBatchDeleted(userMessageLogDtos);

        new FullVerifications() {
        };
    }

    @Test
    public void testNotifyMessageDeletedEmptyList(@Mocked UserMessageLogDto uml1, @Mocked UserMessageLogDto uml2) {

        String backend = "ws";
        List<UserMessageDeletionDto> userMessageLogDtos = Collections.emptyList();

        new Expectations(backendNotificationService) {{
            uml1.getBackend();
            times = 0;
            uml2.getBackend();
            times = 0;

            backendNotificationService.createMessageDeletedEventsForBackend(backend, userMessageLogDtos);
            times = 0;
        }};

        backendNotificationService.notifyMessageBatchDeleted(userMessageLogDtos);

        new FullVerifications() {
        };
    }

    @Test
    public void testNotifyMessageDeleted(
            @Mocked UserMessageLogDto uml1,
            @Mocked UserMessageLogDto uml2) {

        String backend = "ws";
        List<UserMessageDeletionDto> userMessageLogDtos = Arrays.asList(new UserMessageDeletionDto(uml1, ONLY_PAYLOAD), new UserMessageDeletionDto(uml2, ONLY_METADATA));
        List<MessageDeletedEvent> messageIds = Stream
                .of(MESSAGE_ID_ONE, MESSAGE_ID_TWO)
                .map(this::getMessageDeletedEvent)
                .collect(Collectors.toList());

        List<List<MessageDeletedEvent>> calls = new ArrayList<>();

        new Expectations(backendNotificationService) {{
            uml1.getBackend();
            result = backend;
            uml2.getBackend();
            result = backend;
            uml1.isTestMessage();
            result = false;
            uml2.isTestMessage();
            result = false;

            backendNotificationService.createMessageDeletedEventsForBackend(backend, userMessageLogDtos);
            result = messageIds;

            backendNotificationService.createMessageDeleteBatchEvent(backend, withCapture(calls));
        }};

        backendNotificationService.notifyMessageBatchDeleted(userMessageLogDtos);

        assertEquals(1, calls.size());
        assertEquals(2, calls.get(0).size());

        new FullVerifications() {
        };
    }

    @Test
    public void testNotifyMessageDeleted_noBackend(
            @Mocked UserMessageLogDto uml1,
            @Mocked UserMessageLogDto uml2) {

        String backend = "ws";
        List<UserMessageDeletionDto> userMessageLogDtos = Arrays.asList(new UserMessageDeletionDto(uml1, ONLY_PAYLOAD), new UserMessageDeletionDto(uml2, ONLY_METADATA));

        List<List<MessageDeletedEvent>> calls = new ArrayList<>();

        new Expectations(backendNotificationService) {{
            uml1.getBackend();
            result = null;
            uml2.getBackend();
            result = null;
            uml1.isTestMessage();
            result = false;
            uml2.isTestMessage();
            result = false;

            backendNotificationService.createMessageDeletedEventsForBackend(backend, userMessageLogDtos);
            times = 0;

            backendNotificationService.createMessageDeleteBatchEvent(backend, withCapture(calls));
            times = 0;
        }};

        backendNotificationService.notifyMessageBatchDeleted(userMessageLogDtos);

        new FullVerifications() {
        };
    }

    @Test
    @Disabled
    public void testNotifyMessageReceivedFailure(
            @Mocked ErrorResult errorResult,
            @Mocked ServiceEntity serviceEntity,
            @Mocked MessageReceiveFailureEvent messageReceiveFailureEvent) {

        String errorCodeName = "errorCode";
        String errorDetail = "errorDetail";
        String service = "my service";
        String serviceType = "service type";
        String action = "my action";

        UserMessage userMessage = getUserMessage(serviceEntity, action);
        new Expectations(backendNotificationService) {{
            errorResult.getErrorCode().getErrorCodeName();
            result = errorCodeName;

            errorResult.getErrorDetail();
            result = errorDetail;

            serviceEntity.getValue();
            result = service;

            serviceEntity.getType();
            result = serviceType;

            backendNotificationService.isPluginNotificationDisabled();
            result = false;

            backendNotificationService.notifyOfIncoming(messageReceiveFailureEvent, null, MESSAGE_FRAGMENT_RECEIVED_FAILURE, null);

        }};

        backendNotificationService.notifyMessageReceivedFailure(userMessage, errorResult, false);

        Map<String, String> propertiesList = messageReceiveFailureEvent.getProps();
        assertEquals(1, messageReceiveFailureEvent.getProps().size());

        assertEquals(errorCodeName, propertiesList.get(MessageConstants.ERROR_CODE));
        assertEquals(errorDetail, propertiesList.get(MessageConstants.ERROR_DETAIL));
        assertEquals(service, propertiesList.get(MessageConstants.SERVICE));
        assertEquals(serviceType, propertiesList.get(MessageConstants.SERVICE_TYPE));
        assertEquals(action, propertiesList.get(MessageConstants.ACTION));

        new Verifications() {
        };
    }

    private UserMessage getUserMessage(ServiceEntity serviceEntity, String action) {
        UserMessage userMessage = getUserMessage();
        userMessage.setService(serviceEntity);
        ActionEntity action1 = new ActionEntity();
        action1.setValue(action);
        userMessage.setAction(action1);
        return userMessage;
    }

    private UserMessage getUserMessage() {
        return getUserMessage(MSHRole.RECEIVING);
    }
    
    private UserMessage getUserMessage(MSHRole mshRole1) {
        UserMessage userMessage = new UserMessage();
        userMessage.setMessageFragment(true);
        userMessage.setMessageId(MESSAGE_ID);
        userMessage.setEntityId(1L);
        userMessage.setTestMessage(false);
        MSHRoleEntity mshRole = new MSHRoleEntity();
        mshRole.setRole(mshRole1);
        userMessage.setMshRole(mshRole);
        return userMessage;
    }

    @Test
    public void testNotifyMessageReceivedFailure_PluginNotificationDisabled(
            @Mocked ErrorResult errorResult,
            @Mocked BackendFilter matchingBackendFilter) {
        UserMessage userMessage = getUserMessage();
        new Expectations(backendNotificationService) {{
            routingService.getMatchingBackendFilter(userMessage);
            result = matchingBackendFilter;

            matchingBackendFilter.getBackendName();
            result = BACKEND_NAME;

            backendNotificationService.shouldNotify(userMessage, anyString);
            result = false;
        }};

        backendNotificationService.notifyMessageReceivedFailure(userMessage, errorResult, false);

        new FullVerifications() {
        };
    }

    @Test
    public void isPluginNotificationDisabled() {
        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_PLUGIN_NOTIFICATION_ACTIVE);
            result = true;
        }};
        boolean pluginNotificationDisabled = backendNotificationService.isPluginNotificationDisabled();
        assertFalse(pluginNotificationDisabled);

        new FullVerifications() {
        };
    }

    @Test
    public void notifyOfSendSuccess(@Mocked UserMessageLog userMessageLog, @Mocked UserMessage userMessage) {
        new Expectations(backendNotificationService) {{
            userMessageLog.getBackend();
            result = BACKEND_NAME;

            backendNotificationService.shouldNotify(userMessage, anyString);
            result = false;
        }};
        backendNotificationService.notifyOfSendSuccess(userMessage, userMessageLog, false);
        new FullVerifications() {
        };
    }

    @Test
    public void notifyOfSendSuccess_notFragment(@Mocked UserMessageLog userMessageLog) {

        UserMessage userMessage = getUserMessage();
        new Expectations(backendNotificationService) {{
            backendNotificationService.isPluginNotificationDisabled();
            result = false;
            times = 1;

            userMessage.isMessageFragment();
            result = false;
            times = 1;

            userMessageLog.getBackend();
            result = BACKEND_NAME;
            times = 1;

            backendConnectorService.isBackendConnectorEnabled(BACKEND_NAME);
            result = true;

            userMessageLogDao.setAsNotified(userMessageLog);
            times = 1;
        }};
        backendNotificationService.notifyOfSendSuccess(userMessage, userMessageLog, false);
        new Verifications() {
        };
    }

    @Test
    public void notifyOfSendSuccess_fragment(@Mocked UserMessageLog userMessageLog) {

        UserMessage userMessage = getUserMessage();
        new Expectations(backendNotificationService) {{
            backendNotificationService.isPluginNotificationDisabled();
            result = false;
            times = 1;

            userMessageLog.getBackend();
            result = BACKEND_NAME;
            times = 1;

            backendConnectorService.isBackendConnectorEnabled(BACKEND_NAME);
            result = true;

            backendNotificationService.notify((MessageSendSuccessEvent) any, BACKEND_NAME, MESSAGE_FRAGMENT_SEND_SUCCESS, null);
            times = 1;

            userMessageLogDao.setAsNotified(userMessageLog);
            times = 1;
        }};

        backendNotificationService.notifyOfSendSuccess(userMessage, userMessageLog, false);
        new Verifications() {
        };
    }

    @Test
    public void notifyMessageReceived_isPluginNotificationDisabled(
            @Mocked final BackendFilter matchingBackendFilter,
            @Mocked final UserMessage userMessage) {

        new Expectations(backendNotificationService) {{
            matchingBackendFilter.getBackendName();
            result = BACKEND_NAME;

            backendNotificationService.shouldNotify(userMessage, anyString);
            result = false;
            times = 1;
        }};

        backendNotificationService.notifyMessageReceived(matchingBackendFilter, userMessage, false);

        new FullVerifications() {
        };
    }

    @Test
    public void notifyMessageReceived_fragment(
            @Mocked final BackendFilter matchingBackendFilter,
            @Mocked final UserMessage userMessage) {

        new Expectations(backendNotificationService) {{
            matchingBackendFilter.getBackendName();
            result = BACKEND_NAME;

            backendNotificationService.shouldNotify(userMessage, anyString);
            result = false;
        }};

        backendNotificationService.notifyMessageReceived(matchingBackendFilter, userMessage, false);

        new Verifications() {
        };
    }

    @Test
    public void notifyMessageReceived_NotFragment(
            @Mocked final BackendFilter matchingBackendFilter) {
        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            backendNotificationService.shouldNotify(userMessage, anyString);
            result = true;
        }};

        backendNotificationService.notifyMessageReceived(matchingBackendFilter, userMessage, false);

        new Verifications() {
        };
    }

    @Test
    @Disabled
    public void notifyPayloadSubmitted(

            @Mocked PartInfo partInfo,
            @Mocked BackendConnector<?, ?> backendConnector) {
        List<PayloadSubmittedEvent> valueHolderForMultipleInvocations = new ArrayList<>();

        UserMessage userMessage = getUserMessage();


        new Expectations(backendNotificationService) {{
            testMessageValidator.checkTestMessage(userMessage);
            result = false;

            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = backendConnector;

            partInfo.getHref();
            result = HREF;

            partInfo.getMime();
            result = MIME;

            backendConnector.payloadSubmittedEvent(withCapture(valueHolderForMultipleInvocations));
            times = 1;
        }};

        backendNotificationService.notifyPayloadSubmitted(userMessage, ORIGINAL_FILENAME, partInfo, BACKEND_NAME, false);

        new FullVerifications() {
        };

        assertEquals(1, valueHolderForMultipleInvocations.size());
        assertEquals(HREF, valueHolderForMultipleInvocations.get(0).getCid());
        assertEquals(ORIGINAL_FILENAME, valueHolderForMultipleInvocations.get(0).getFileName());
        assertEquals(MESSAGE_ID, valueHolderForMultipleInvocations.get(0).getMessageId());
        assertEquals(MIME, valueHolderForMultipleInvocations.get(0).getMime());
    }

    @Test
    public void notifyPayloadSubmitted_test(
            @Mocked PartInfo partInfo) {

        backendNotificationService.notifyPayloadSubmitted(getUserMessage(), ORIGINAL_FILENAME, partInfo, BACKEND_NAME, false);

        new Verifications() {
        };
    }

    @Test
    @Disabled
    public void notifyPayloadProcessed(

            @Mocked PartInfo partInfo,
            @Mocked BackendConnector<?, ?> backendConnector) {
        List<PayloadProcessedEvent> payloadList = new ArrayList<>();
        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            testMessageValidator.checkTestMessage(userMessage);
            result = false;

            backendConnectorProvider.getBackendConnector(BACKEND_NAME);
            result = backendConnector;

            partInfo.getHref();
            result = HREF;

            partInfo.getMime();
            result = MIME;
            userMessageServiceHelper.getProperties(userMessage);
            userMessageServiceHelper.getPartyFrom(userMessage);


            backendConnector.payloadProcessedEvent(withCapture(payloadList));
            times = 1;


        }};

        backendNotificationService.notifyPayloadProcessed(userMessage, ORIGINAL_FILENAME, partInfo, BACKEND_NAME, false);

        new FullVerifications() {
        };

        assertEquals(1, payloadList.size());
        assertEquals(HREF, payloadList.get(0).getCid());
        assertEquals(ORIGINAL_FILENAME, payloadList.get(0).getFileName());
        assertEquals(MESSAGE_ID, payloadList.get(0).getMessageId());
        assertEquals(MIME, payloadList.get(0).getMime());
    }

    @Test
    public void notifyPayloadProcessed_test(

            @Mocked PartInfo partInfo) {
        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            backendConnectorService.isBackendConnectorEnabled(anyString);
            result = true;

            backendNotificationService.isPluginNotificationDisabled();
            result = false;

        }};

        backendNotificationService.notifyPayloadProcessed(userMessage, ORIGINAL_FILENAME, partInfo, BACKEND_NAME, false);

        new Verifications() {
        };

    }

    @Test
    public void notifyOfIncoming_matchingBackendFilterNull(

            @Mocked NotificationType notificationType,
            @Mocked final DeliverMessageEvent messageEvent) {


        backendNotificationService.notifyOfIncoming(messageEvent, null, notificationType, null);

        //It's not fullVerification because it was raising an UnexpectedInvocation on Queue#toString() (for logging)
        new Verifications() {{
            jmsManager.sendMessageToQueue((JmsMessage) any, unknownReceiverQueue);
            times = 1;
        }};
    }

    @Test
    @Disabled
    public void notifyOfIncoming(
            @Mocked BackendFilter matchingBackendFilter,
            @Mocked final DeliverMessageEvent messageEvent) {

        new Expectations(backendNotificationService) {{
            matchingBackendFilter.getBackendName();
            result = BACKEND_NAME;

            backendNotificationService.notify(messageEvent, BACKEND_NAME, MESSAGE_RECEIVED, null);
            times = 1;
        }};

        backendNotificationService.notifyOfIncoming(messageEvent, matchingBackendFilter, MESSAGE_RECEIVED, null);

        new Verifications() {{
            //routingService.getMatchingBackendFilter(userMessage);
        }};
    }


    @Test
    @Disabled
    public void notifyOfIncoming(
            @Mocked BackendFilter matchingBackendFilter,
            @Mocked MessageEvent messageEvent) {

        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            routingService.getMatchingBackendFilter(userMessage);
            result = matchingBackendFilter;

            backendNotificationService.notifyOfIncoming(messageEvent, matchingBackendFilter, MESSAGE_RECEIVED, null);
            times = 1;
        }};

        backendNotificationService.notifyOfIncoming(messageEvent, matchingBackendFilter, MESSAGE_RECEIVED, null);

        new FullVerifications() {
        };
    }


    @Test
    public void notifyOfSendFailure_isPluginNotificationDisabled(@Mocked UserMessageLog userMessageLog, @Mocked UserMessage userMessage) {
        new Expectations(backendNotificationService) {{
            backendNotificationService.isPluginNotificationDisabled();
            result = true;
            userMessageLog.getBackend();
            result = "FSPlugin";
        }};
        backendNotificationService.notifyOfSendFailure(userMessage, userMessageLog, false);
        new FullVerifications() {
        };
    }

    @Test
    public void notifyOfSendFailure_fragment(@Mocked UserMessageLog userMessageLog) {
        UserMessage userMessage = getUserMessage();

        new Expectations(backendNotificationService) {{
            backendNotificationService.isPluginNotificationDisabled();
            result = false;

            userMessageLog.getBackend();
            result = BACKEND_NAME;

            backendConnectorService.isBackendConnectorEnabled(BACKEND_NAME);
            result = true;

        }};

        backendNotificationService.notifyOfSendFailure(userMessage, userMessageLog, false);

        new Verifications() {{
            userMessageLogDao.setAsNotified(userMessageLog);
            times = 1;
        }};
    }

    @Test
    public void notifyOfSendFailure_NoFragment(@Mocked UserMessageLog userMessageLog, @Mocked UserMessage userMessage) {
        new Expectations(backendNotificationService) {{
            backendNotificationService.isPluginNotificationDisabled();
            result = false;

            userMessageLog.getBackend();
            result = BACKEND_NAME;

            backendConnectorService.isBackendConnectorEnabled(BACKEND_NAME);
            result = true;

            userMessage.isMessageFragment();
            result = false;

            backendNotificationService.notify((MessageSendFailedEvent) any, BACKEND_NAME, NotificationType.MESSAGE_SEND_FAILURE, null);
            times = 1;
        }};

        backendNotificationService.notifyOfSendFailure(userMessage, userMessageLog, false);

        new Verifications() {{
            userMessageLogDao.setAsNotified(userMessageLog);
            times = 1;
        }};
    }

    @Test
    public void getMessageProperties(@Mocked UserMessageLog messageLog,
                                     @Mocked UserMessage userMessage) {
        MessageStatus newStatus = MessageStatus.ACKNOWLEDGED;
        Map<String, String> props = new HashMap<>();
        props.put(MessageConstants.FINAL_RECIPIENT, FINAL_RECIPIENT);
        props.put(MessageConstants.ORIGINAL_SENDER, ORIGINAL_SENDER);
        new Expectations() {{
            messageLog.getMessageStatus();
            result = MessageStatus.SEND_ENQUEUED;

            userMessage.getService().getValue();
            result = "CollabInfoValue";

            userMessage.getService().getType();
            result = "CollabInfoType";

            userMessage.getActionValue();
            result = "CollabInfoAction";

            userMessageServiceHelper.getProperties(userMessage);
            result = props;

        }};

        Map<String, String> messageProperties = backendNotificationService.getMessageStatusChangedProperties(messageLog, userMessage, newStatus, TIMESTAMP);

        assertThat(messageProperties.size(), is(17));
        assertThat(messageProperties.get(MessageConstants.STATUS_FROM), is(MessageStatus.SEND_ENQUEUED.toString()));
        assertThat(messageProperties.get(MessageConstants.STATUS_TO), is(MessageStatus.ACKNOWLEDGED.toString()));
        assertThat(messageProperties.get(MessageConstants.CHANGE_TIMESTAMP), is(String.valueOf(TIMESTAMP.getTime())));
        assertThat(messageProperties.get(MessageConstants.SERVICE), is("CollabInfoValue"));
        assertThat(messageProperties.get(MessageConstants.SERVICE_TYPE), is("CollabInfoType"));
        assertThat(messageProperties.get(MessageConstants.ACTION), is("CollabInfoAction"));
        assertThat(messageProperties.get(MessageConstants.FINAL_RECIPIENT), is(FINAL_RECIPIENT));
        assertThat(messageProperties.get(MessageConstants.ORIGINAL_SENDER), is(ORIGINAL_SENDER));

        new Verifications() {
        };

    }

    @Test
    public void getMessageProperties_noMessage_NoUserMessage(@Mocked UserMessageLog messageLog) {
        MessageStatus newStatus = MessageStatus.ACKNOWLEDGED;

        new Expectations() {{
            messageLog.getMessageStatus();
            result = null;

        }};

        Map<String, String> messageProperties = backendNotificationService.getMessageStatusChangedProperties(messageLog, null, newStatus, TIMESTAMP);

        assertThat(messageProperties.size(), is(2));
        assertThat(messageProperties.get(MessageConstants.STATUS_TO), is(MessageStatus.ACKNOWLEDGED.toString()));
        assertThat(messageProperties.get(MessageConstants.CHANGE_TIMESTAMP), is(String.valueOf(TIMESTAMP.getTime())));

        new FullVerifications() {
        };
    }

    @Test
    public void notifyMessageDeleted_test(@Mocked UserMessageLog userMessageLog, @Mocked UserMessage userMessage) {
        new Expectations(backendNotificationService) {{
            backendConnectorService.isBackendConnectorEnabled(anyString);
            result = true;

            backendNotificationService.isPluginNotificationDisabled();
            result = false;

            userMessage.isTestMessage();
            result = false;
        }};

        backendNotificationService.notifyMessageDeleted(userMessage, userMessageLog, false, null);
        new Verifications() {
        };

    }

    @Test
    public void notifyMessageDeleted_noBackend(@Mocked UserMessageLog userMessageLog, @Mocked UserMessage userMessage) {
        new Expectations(backendNotificationService) {{
            backendNotificationService.isPluginNotificationDisabled();
            result = false;

            backendConnectorService.isBackendConnectorEnabled(anyString);
            result = true;

            userMessage.isTestMessage();
            result = false;

            userMessageLog.getBackend();
            result = "";

            userMessage.toString();
        }};

        backendNotificationService.notifyMessageDeleted(userMessage, userMessageLog, false, null);

        new Verifications() {
        };
    }

    @Test
    @Disabled
    public void notifyMessageDeleted(@Mocked UserMessageLog userMessageLog,
                                     @Mocked UserMessage userMessage) {

        Map<String, String> props = new HashMap<>();
        long messageEntityId = 1L;
        new Expectations(backendNotificationService) {{
            userMessage.isTestMessage();
            result = false;

            userMessageLog.getBackend();
            result = "backend";

            userMessage.getMessageId();
            result = MESSAGE_ID;

            userMessageLog.getEntityId();
            result = messageEntityId;

            userMessage.getRefToMessageId();
            result = "ref";

            userMessageServiceHelper.getProperties(userMessage);
            result = props;

            backendConnectorDelegate.messageDeletedEvent(
                    "backend",
                    (MessageDeletedEvent) any);
            times = 1;

        }};

        backendNotificationService.notifyMessageDeleted(userMessage, userMessageLog, false, null);

        new FullVerifications() {
        };
    }

    @Test
    public void notifyAsync(
            @Mocked AsyncNotificationConfiguration asyncNotificationConfiguration,
            @Mocked NotificationType notificationType,
            @Mocked Queue backendNotificationQueue,
            @Mocked MessageEvent messageEvent) throws JsonProcessingException {
        Map<String, String> properties = new HashMap<>();
        new Expectations() {{
            messageEvent.getMessageEntityId();
            result = entityId;

            messageEvent.getMessageId();
            result = MESSAGE_ID;

            asyncNotificationConfiguration.getBackendNotificationQueue();
            result = backendNotificationQueue;

            asyncNotificationConfiguration.getBackendConnector().getName();
            result = "BackEnd";

            metricRegistry.timer(anyString);
            result = new Timer();

            jmsManager.sendMessageToQueue((JmsMessage) any, backendNotificationQueue);
            times = 1;

            domibusJsonMapper.writeValueAsString(messageEvent);
        }};

        long messageEntityId = 1L;
        backendNotificationService.notifyAsync(messageEvent, asyncNotificationConfiguration, MSHRole.SENDING, notificationType, properties);

        new Verifications() {
        };
    }

    @Test
    public void notifySync_noPluginEventNotifier(
            @Mocked BackendConnector<?, ?> backendConnector,
            @Mocked AsyncNotificationConfiguration asyncNotificationConfiguration,
            @Mocked NotificationType notificationType,
            @Mocked MessageEvent messageEvent) {
        Map<String, String> properties = new HashMap<>();
        new Expectations() {{
            backendConnector.getName();
            result = "backend";

            pluginEventNotifierProvider.getPluginEventNotifier(notificationType);
            result = null;
        }};

        backendNotificationService.notifySync(messageEvent, backendConnector, notificationType);

        new FullVerifications() {
        };
    }

    @Test
    public void notifySync_noListener(
            @Mocked BackendConnector<?, ?> backendConnector,
            @Mocked AsyncNotificationConfiguration asyncNotificationConfiguration,
            @Mocked NotificationType notificationType,
            @Mocked PluginEventNotifier pluginEventNotifier,
            @Mocked MessageEvent messageEvent) {
        Map<String, String> properties = new HashMap<>();
        new Expectations() {{
            backendConnector.getName();
            result = "backend";

            pluginEventNotifierProvider.getPluginEventNotifier(notificationType);
            result = pluginEventNotifier;
        }};

        final long messageEntityId = 1L;
        backendNotificationService.notifySync(messageEvent, backendConnector, notificationType);

        new FullVerifications() {{
            pluginEventNotifier.notifyPlugin(messageEvent, backendConnector);
            times = 1;
        }};
    }

    @Test
    public void notifySync_ok(
            @Mocked BackendConnector<?, ?> backendConnector,
            @Mocked NotificationListener asyncNotificationConfiguration,
            @Mocked NotificationType notificationType,
            @Mocked PluginEventNotifier pluginEventNotifier,
            @Mocked MessageEvent messageEvent) {
        Map<String, String> properties = new HashMap<>();
        new Expectations() {{
            backendConnector.getName();
            result = "backend";

            pluginEventNotifierProvider.getPluginEventNotifier(notificationType);
            result = pluginEventNotifier;
        }};

        final long messageEntityId = 1L;
        backendNotificationService.notifySync(messageEvent, backendConnector, notificationType);

        new FullVerifications() {{
            pluginEventNotifier.notifyPlugin(messageEvent, backendConnector);
            times = 1;
        }};
    }

    @Test
    public void shouldNotifyAsync_withoutConfiguration_withoutLegConfigFlag() {
        assertFalse(backendNotificationService.shouldNotifyAsync(null, null));
    }

    @Test
    public void shouldNotifyAsync_withoutConfiguration_legConfigFlagFalse() {
        assertFalse(backendNotificationService.shouldNotifyAsync(null, false));
    }

    @Test
    public void shouldNotifyAsync_withoutConfiguration_legConfigFlagTrue() {
        assertThrows(DomibusPropertyException.class, () -> backendNotificationService.shouldNotifyAsync(null, true));
    }

    @Test
    public void shouldNotifyAsync_withConfiguration_legConfigFlagFalse(@Mocked AsyncNotificationConfiguration asyncNotificationConfiguration, @Mocked Queue queue) {
        new Expectations() {{
            asyncNotificationConfiguration.getBackendNotificationQueue();
            result = queue;
        }};

        assertFalse(backendNotificationService.shouldNotifyAsync(asyncNotificationConfiguration, false));
    }

    @Test
    public void shouldNotifyAsync_withConfiguration_legConfigFlagTrue(@Mocked AsyncNotificationConfiguration asyncNotificationConfiguration, @Mocked Queue queue) {
        new Expectations() {{
            asyncNotificationConfiguration.getBackendNotificationQueue();
            result = queue;
        }};

        assertTrue(backendNotificationService.shouldNotifyAsync(asyncNotificationConfiguration, true));
    }

}
