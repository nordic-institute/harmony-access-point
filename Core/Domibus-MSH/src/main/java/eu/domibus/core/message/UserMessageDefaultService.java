package eu.domibus.core.message;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.jms.JMSManager;
import eu.domibus.api.jms.JMSMessageBuilder;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.message.UserMessageException;
import eu.domibus.api.messaging.MessageNotFoundException;
import eu.domibus.api.messaging.MessagingException;
import eu.domibus.api.model.*;
import eu.domibus.api.payload.PartInfoService;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.DomibusStringUtil;
import eu.domibus.api.util.FileServiceUtil;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.converter.MessageCoreMapper;
import eu.domibus.core.jms.DispatchMessageCreator;
import eu.domibus.core.message.converter.MessageConverterService;
import eu.domibus.core.message.nonrepudiation.NonRepudiationService;
import eu.domibus.core.message.signal.SignalMessageDao;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.plugin.notification.BackendNotificationService;
import eu.domibus.core.scheduler.ReprogrammableService;
import eu.domibus.jms.spi.InternalJMSConstants;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.logging.MDCKey;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.jms.Queue;
import java.io.*;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MESSAGE_DOWNLOAD_MAX_SIZE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PAYLOAD_BUSINESS_CONTENT_ATTACHMENT_ENABLED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PAYLOAD_BUSINESS_CONTENT_ATTACHMENT;
import static eu.domibus.common.MessageDeleteScope.*;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
@Service
// TODO: EDELIVERY-11952 class too large, too many autowired services; needs splitting
public class UserMessageDefaultService implements UserMessageService {

    public static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageDefaultService.class);
    public static final int BATCH_SIZE = 100;
    static final String PAYLOAD_NAME = "PayloadName";
    static final String MIME_TYPE = "MimeType";

    @Autowired
    @Qualifier(InternalJMSConstants.SEND_MESSAGE_QUEUE)
    private Queue sendMessageQueue;

    @Autowired
    @Qualifier(InternalJMSConstants.SEND_LARGE_MESSAGE_QUEUE)
    private Queue sendLargeMessageQueue;

    @Autowired
    @Qualifier(InternalJMSConstants.SPLIT_AND_JOIN_QUEUE)
    private Queue splitAndJoinQueue;

    @Autowired
    @Qualifier(InternalJMSConstants.SEND_PULL_RECEIPT_QUEUE)
    private Queue sendPullReceiptQueue;

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    private SignalMessageDao signalMessageDao;

    @Autowired
    private UserMessageLogDefaultService userMessageLogService;

    @Autowired
    private UserMessageServiceHelper userMessageServiceHelper;

    @Autowired
    protected UserMessagePriorityService userMessagePriorityService;

    @Autowired
    private BackendNotificationService backendNotificationService;

    @Autowired
    private JMSManager jmsManager;

    @Autowired
    private MessageCoreMapper messageCoreMapper;

    @Autowired
    MessageConverterService messageConverterService;

    @Autowired
    private AuditService auditService;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    DateUtil dateUtil;

    @Autowired
    NonRepudiationService nonRepudiationService;

    @Autowired
    protected PartInfoService partInfoService;

    @Autowired
    private ReprogrammableService reprogrammableService;

    @Autowired
    private FileServiceUtil fileServiceUtil;

    @Autowired
    private DomibusStringUtil domibusStringUtil;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Override
    @Transactional(readOnly = true)
    public String getFinalRecipient(String messageId, MSHRole mshRole) {
        final UserMessage userMessage = userMessageDao.findByMessageId(messageId, mshRole);
        if (userMessage == null) {
            LOG.debug("Message [{}]-[{}] does not exist", messageId, mshRole);
            return null;
        }
        return userMessageServiceHelper.getFinalRecipientValue(userMessage);
    }

    @Override
    @Transactional(readOnly = true)
    public String getOriginalSender(String messageId, MSHRole mshRole) {
        final UserMessage userMessage = userMessageDao.findByMessageId(messageId, mshRole);
        if (userMessage == null) {
            LOG.debug("Message [{}]-[{}] does not exist", messageId, mshRole);
            return null;
        }
        return userMessageServiceHelper.getOriginalSender(userMessage);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getFailedMessages(String finalRecipient, String originalUser) {
        LOG.debug("Provided finalRecipient is [{}]", finalRecipient);
        return userMessageLogService.findFailedMessages(finalRecipient, originalUser);
    }

    @Override
    @Transactional(readOnly = true)
    public Long getFailedMessageElapsedTime(String messageId) {
        final UserMessageLog userMessageLog = getFailedMessage(messageId);
        final Date failedDate = userMessageLog.getFailed();
        if (failedDate == null) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Could not compute failed elapsed time for message [" + messageId + "]: failed date is empty");
        }
        // The failure moment is read back from a whole-second column, and an engine that
        // rounds a fractional timestamp stores a failure at .500 or later as the next second,
        // so the stored moment can sit ahead of the clock for up to half a second. The answer
        // is a duration and never goes below zero.
        return Math.max(0L, System.currentTimeMillis() - failedDate.getTime());
    }

    @Transactional
    @Override
    public void sendEnqueuedOrWaitingMessage(String messageId, Long messageEntityId) {
        LOG.info("Sending message [{}]", messageId);

        final UserMessageLog userMessageLog = messageEntityId == null ? userMessageLogService.findByMessageId(messageId, MSHRole.SENDING) : userMessageLogService.findByEntityId(messageEntityId);
        if (userMessageLog == null) {
            throw new MessageNotFoundException(messageId, MSHRole.SENDING);
        }
        switch (userMessageLog.getMessageStatus()) {
            case WAITING_FOR_RETRY: sendWaitingMessage(userMessageLog); break;
            case SEND_ENQUEUED: sendEnqueuedMessage(userMessageLog); break;
            default:
                LOG.error("Message [{}] has status [{}]. Only [{}] and [{}] statuses allow unscheduled sending",
                        messageId, userMessageLog.getMessageStatus(), MessageStatus.SEND_ENQUEUED, MessageStatus.WAITING_FOR_RETRY);
                throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Message [" + messageId + "] status is not ["
                        + MessageStatus.SEND_ENQUEUED + "] nor [" + MessageStatus.WAITING_FOR_RETRY + "]");
        }
    }

    private void validateWaitingTimeBeforeResend(UserMessageLog userMessageLog) {
        if (userMessageLog.getModificationTime() == null) {
            LOG.debug("Assuming valid since there is no modification time available to assess the waiting time validity for message [{}]", userMessageLog.getUserMessage().getMessageId());
            return;
        }

        int resendButtonDelayMinutes = domibusPropertyProvider.getIntegerProperty(DOMIBUS_RESEND_BUTTON_ENABLED_DELAY_MINUTES);
        if (resendButtonDelayMinutes == 0) {
            // Configuring no delay means no waiting at all, and it has to be read here rather than
            // fall out of the arithmetic below. The modification time is read back from the
            // database, and an engine that rounds a fractional timestamp to the second stores a
            // moment later than the one that wrote it, so with a zero delay the comparison would
            // refuse a resend for as long as that moment stays ahead and would say to wait zero
            // minutes while doing it.
            LOG.debug("No waiting time is configured before resending message [{}]", userMessageLog.getUserMessage().getMessageId());
            return;
        }
        Date delayEnd = DateUtils.addMinutes(userMessageLog.getModificationTime(), resendButtonDelayMinutes);
        Date currentDate = new Date();
        if (delayEnd.after(currentDate)) {
            LOG.trace("Modification Time: [{}], currentDate: [{}], resendButtonDelayMinutes: [{}] ", userMessageLog.getModificationTime(), currentDate,  resendButtonDelayMinutes);
            throw new UserMessageException("You have to wait " + dateUtil.getDiffMinutesBetweenDates(delayEnd, currentDate)
                    + " minutes before resending the message [" + userMessageLog.getUserMessage().getMessageId() + "]");
        }
    }

    @Transactional
    @Override
    public void sendEnqueuedMessage(String messageId) {
        LOG.info("Sending SEND_ENQUEUED message with message id [{}]", messageId);

        final UserMessageLog userMessageLog = userMessageLogService.findByMessageId(messageId, MSHRole.SENDING);
        if (userMessageLog == null) {
            throw new MessageNotFoundException(messageId, MSHRole.SENDING);
        }
        sendEnqueuedMessage(userMessageLog);
    }

    @Transactional
    @Override
    public void sendEnqueuedMessage(UserMessageLog userMessageLog) {
        LOG.info("Sending SEND_ENQUEUED message [{}]", userMessageLog);
        String messageId = userMessageLog.getUserMessage().getMessageId();
        if (MessageStatus.SEND_ENQUEUED != userMessageLog.getMessageStatus()) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Message [" + messageId + "] status is not ["
                    + MessageStatus.SEND_ENQUEUED + "]");
        }
        validateWaitingTimeBeforeResend(userMessageLog);
        if (messageIsAlreadyScheduled(userMessageLog)) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Message [" + messageId + "] was already scheduled at [" + userMessageLog.getNextAttempt() + "]");
        }
        resendMessage(userMessageLog);
    }

    @Transactional
    @Override
    public void sendWaitingMessage(String messageId) {
        LOG.info("Sending WAITING_FOR_RETRY message with message id [{}]", messageId);
        final UserMessageLog userMessageLog = userMessageLogService.findByMessageId(messageId, MSHRole.SENDING);
        if (userMessageLog == null) {
            throw new MessageNotFoundException(messageId, MSHRole.SENDING);
        }
        sendWaitingMessage(userMessageLog);
    }

    @Transactional
    @Override
    public void sendWaitingMessage(UserMessageLog userMessageLog) {
        LOG.info("Sending WAITING_FOR_RETRY message [{}]", userMessageLog);
        String messageId = userMessageLog.getUserMessage().getMessageId();
        if (MessageStatus.WAITING_FOR_RETRY != userMessageLog.getMessageStatus()) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Message [" + messageId + "] status is not ["
                    + MessageStatus.WAITING_FOR_RETRY + "]");
        }
        validateWaitingTimeBeforeResend(userMessageLog);
        resendMessage(userMessageLog);
    }

    private void resendMessage(UserMessageLog userMessageLog) {
        final UserMessage userMessage = userMessageDao.findByEntityId(userMessageLog.getEntityId());

        reprogrammableService.setRescheduleInfo(userMessageLog, new Date());
        userMessageLogService.update(userMessageLog);
        scheduleSending(userMessage, userMessageLog);
    }

    private boolean messageIsAlreadyScheduled(UserMessageLog userMessageLog) {
        if (userMessageLog.getNextAttempt() != null) {
            ZonedDateTime nextAttempt = ZonedDateTime.ofInstant(userMessageLog.getNextAttempt().toInstant(), ZoneOffset.UTC);
            ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
            return nextAttempt.isAfter(now);
        }
        return false;
    }

    protected Integer getUserMessagePriority(UserMessage userMessage) {
        String service = userMessageServiceHelper.getService(userMessage);
        String action = userMessageServiceHelper.getAction(userMessage);
        Integer priority = userMessagePriorityService.getPriority(service, action);
        LOG.debug("Determined priority [{}]", priority);

        return priority;
    }


    public void scheduleSending(UserMessage userMessage, UserMessageLog userMessageLog) {
        scheduleSending(userMessage, userMessageLog, getDispatchMessageCreator(userMessage.getMessageId(), userMessage.getEntityId()).createMessage());
    }

    protected DispatchMessageCreator getDispatchMessageCreator(String userMessageId, long userMessageEntityId) {
        return new DispatchMessageCreator(userMessageId, userMessageEntityId);
    }

    /**
     * It sends the JMS message to either {@code sendMessageQueue} or {@code sendLargeMessageQueue}
     */
    protected void scheduleSending(final UserMessage userMessage, final UserMessageLog userMessageLog, JmsMessage jmsMessage) {
        scheduleSending(userMessage, userMessage.getMessageId(), userMessageLog, jmsMessage);
    }

    @Timer(clazz = UserMessageDefaultService.class, value = "scheduleSending")
    @Counter(clazz = UserMessageDefaultService.class, value = "scheduleSending")
    protected void scheduleSending(final UserMessage userMessage, final String messageId, UserMessageLog userMessageLog, JmsMessage jmsMessage) {
        if (userMessage.isSplitAndJoin()) {
            LOG.debug("Sending message to sendLargeMessageQueue");
            jmsManager.sendMessageToQueue(jmsMessage, sendLargeMessageQueue);
        } else {
            Integer priority = getUserMessagePriority(userMessage);
            jmsMessage.setPriority(priority);
            LOG.debug("Sending message to sendMessageQueue");
            jmsManager.sendMessageToQueue(jmsMessage, sendMessageQueue);
        }

        LOG.debug("Updating UserMessageLog for message id [{}]", messageId);
        userMessageLog.setScheduled(new Date());
        userMessageLogService.update(userMessageLog);
    }

    @Override
    public void scheduleSourceMessageSending(String messageId, Long messageEntityId) {
        LOG.debug("Sending message to sendLargeMessageQueue");
        final JmsMessage jmsMessage = getDispatchMessageCreator(messageId, messageEntityId).createMessage();
        jmsManager.sendMessageToQueue(jmsMessage, sendLargeMessageQueue);
    }

    @Override
    public void scheduleSplitAndJoinSendFailed(String groupId, String errorDetail) {
        LOG.debug("Scheduling marking the group [{}] as failed", groupId);

        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(UserMessageService.MSG_TYPE, UserMessageService.COMMAND_SPLIT_AND_JOIN_SEND_FAILED)
                .property(UserMessageService.MSG_GROUP_ID, groupId)
                .property(UserMessageService.MSG_EBMS3_ERROR_DETAIL, errorDetail)
                .build();
        jmsManager.sendMessageToQueue(jmsMessage, splitAndJoinQueue);
    }

    @Override
    public void scheduleSetUserMessageFragmentAsFailed(String messageId, MSHRole role) {
        LOG.debug("Scheduling marking the UserMessage fragment [{}] as failed", messageId);

        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(UserMessageService.MSG_TYPE, UserMessageService.COMMAND_SET_MESSAGE_FRAGMENT_AS_FAILED)
                .property(UserMessageService.MSG_USER_MESSAGE_ID, messageId)
                .property(UserMessageService.MSG_MSH_ROLE, role.name())
                .build();
        jmsManager.sendMessageToQueue(jmsMessage, splitAndJoinQueue);
    }

    @Override
    public void scheduleSourceMessageRejoinFile(String groupId, String backendName) {
        LOG.debug("Scheduling the SourceMessage file rejoining for group [{}]", groupId);

        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(UserMessageService.MSG_TYPE, UserMessageService.COMMAND_SOURCE_MESSAGE_REJOIN_FILE)
                .property(UserMessageService.MSG_GROUP_ID, groupId)
                .property(UserMessageService.MSG_BACKEND_NAME, backendName)
                .build();
        jmsManager.sendMessageToQueue(jmsMessage, splitAndJoinQueue);
    }

    @Override
    public void scheduleSourceMessageRejoin(String groupId, String file, String backendName) {
        LOG.debug("Scheduling the SourceMessage rejoining for group [{}] from file [{}]", groupId, file);

        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(UserMessageService.MSG_TYPE, UserMessageService.COMMAND_SOURCE_MESSAGE_REJOIN)
                .property(UserMessageService.MSG_GROUP_ID, groupId)
                .property(UserMessageService.MSG_SOURCE_MESSAGE_FILE, file)
                .property(UserMessageService.MSG_BACKEND_NAME, backendName)
                .build();
        jmsManager.sendMessageToQueue(jmsMessage, splitAndJoinQueue);
    }

    @Override
    public void scheduleSourceMessageReceipt(String messageId, String pmodeKey) {
        LOG.debug("Scheduling the SourceMessage receipt for message [{}]", messageId);

        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(UserMessageService.MSG_TYPE, UserMessageService.COMMAND_SOURCE_MESSAGE_RECEIPT)
                .property(UserMessageService.MSG_SOURCE_MESSAGE_ID, messageId)
                .property(UserMessageService.MSG_MSH_ROLE, MSHRole.SENDING.name())
                .property(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, pmodeKey)
                .build();
        jmsManager.sendMessageToQueue(jmsMessage, splitAndJoinQueue);
    }

    @Override
    public void scheduleSendingSignalError(String messageId, String ebMS3ErrorCode, String errorDetail, String pmodeKey) {
        LOG.debug("Scheduling sending the Signal error for message [{}]", messageId);

        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(UserMessageService.MSG_TYPE, UserMessageService.COMMAND_SEND_SIGNAL_ERROR)
                .property(UserMessageService.MSG_USER_MESSAGE_ID, messageId)
                .property(UserMessageService.MSG_MSH_ROLE, MSHRole.SENDING.name())
                .property(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, pmodeKey)
                .property(UserMessageService.MSG_EBMS3_ERROR_CODE, ebMS3ErrorCode)
                .property(UserMessageService.MSG_EBMS3_ERROR_DETAIL, errorDetail)
                .build();
        jmsManager.sendMessageToQueue(jmsMessage, splitAndJoinQueue);
    }

    @Override
    public void scheduleSplitAndJoinReceiveFailed(String groupId, String sourceMessageId, String errorCode, String errorDetail) {
        LOG.debug("Scheduling marking the SplitAndJoin receive failed for group [{}]", groupId);

        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(UserMessageService.MSG_TYPE, UserMessageService.COMMAND_SPLIT_AND_JOIN_RECEIVE_FAILED)
                .property(UserMessageService.MSG_GROUP_ID, groupId)
                .property(UserMessageService.MSG_SOURCE_MESSAGE_ID, sourceMessageId)
                .property(UserMessageService.MSG_MSH_ROLE, MSHRole.RECEIVING.name())
                .property(UserMessageService.MSG_EBMS3_ERROR_CODE, errorCode)
                .property(UserMessageService.MSG_EBMS3_ERROR_DETAIL, errorDetail)
                .build();
        jmsManager.sendMessageToQueue(jmsMessage, splitAndJoinQueue);
    }

    @Override
    public void scheduleSendingPullReceipt(final String messageId, final Long messageEntityId, final String pmodeKey) {
        scheduleSendingPullReceipt(messageId, messageEntityId, pmodeKey, 0);
    }

    @Override
    public void scheduleSendingPullReceipt(final String messageId, final Long messageEntityId, final String pmodeKey, final int retryCount) {
        final JmsMessage jmsMessage = JMSMessageBuilder
                .create()
                .property(PULL_RECEIPT_REF_TO_MESSAGE_ID, messageId)
                .property(MessageConstants.MESSAGE_ENTITY_ID, messageEntityId == null ? null : messageEntityId.toString())
                .property(UserMessageService.MSG_MSH_ROLE, MSHRole.SENDING.name())
                .property(MessageConstants.RETRY_COUNT, String.valueOf(retryCount))
                .property(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, pmodeKey)
                .build();
        LOG.debug("Sending message to sendPullReceiptQueue");
        jmsManager.sendMessageToQueue(jmsMessage, sendPullReceiptQueue);
    }

    @Override
    @Transactional(readOnly = true)
    public eu.domibus.api.usermessage.domain.UserMessage getMessage(String messageId, MSHRole mshRole) {
        final UserMessage userMessageByMessageId = getMessageEntity(messageId, mshRole);
        return messageCoreMapper.userMessageToUserMessageApi(userMessageByMessageId);
    }

    @Override
    @Transactional(readOnly = true)
    public UserMessage getMessageEntity(String messageId, MSHRole role) {
        return userMessageDao.findByMessageId(messageId, role);
    }

    @Override
    @Transactional(readOnly = true)
    public UserMessage getMessageEntity(Long messageEntityId) {
        return userMessageDao.findByEntityId(messageEntityId);
    }

    @Transactional
    @Override
    public void deleteFailedMessage(String messageId) {
        getFailedMessage(messageId);
        deleteMessage(messageId, MSHRole.SENDING);
    }

    @Transactional
    @Override
    public void deleteMessageNotInFinalStatus(String messageId, MSHRole mshRole) {
        UserMessageLog mes = getMessageNotInFinalStatus(messageId, mshRole);
        deleteMessage(messageId, mes.getMshRole().getRole());
    }

    @Transactional
    @Override
    public void deleteMessageInFinalStatus(String messageId, MSHRole mshRole) {
        UserMessageLog mes = getMessageInFinalStatus(messageId, mshRole);
        deleteMessage(messageId, mes.getMshRole().getRole());
    }

    protected UserMessageLog getMessageInFinalStatus(String messageId, MSHRole mshRole) {
        UserMessageLog userMessageLog = getNonDeletedUserMessageLog(messageId, mshRole);

        if (MessageStatus.getNotFinalStates().contains(userMessageLog.getMessageStatus())) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_009, "Message [" + messageId + "] is not in final state [" + userMessageLog.getMessageStatus().name() + "]");
        }

        return userMessageLog;
    }

    protected UserMessageLog getFailedMessage(String messageId) {
        final UserMessageLog userMessageLog = userMessageLogService.findByMessageId(messageId, MSHRole.SENDING); // is it always???
        if (userMessageLog == null) {
            throw new MessageNotFoundException(messageId, MSHRole.SENDING);
        }
        if (MessageStatus.SEND_FAILURE != userMessageLog.getMessageStatus()) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Message [" + messageId + "] status is not [" + MessageStatus.SEND_FAILURE + "]");
        }
        return userMessageLog;
    }

    protected UserMessageLog getMessageNotInFinalStatus(String messageId, MSHRole mshRole) {
        UserMessageLog userMessageLog = userMessageLogService.findByMessageId(messageId, mshRole);

        if (userMessageLog == null) {
            throw new MessageNotFoundException(messageId);
        }

        if (MessageStatus.getSuccessfulStates().contains(userMessageLog.getMessageStatus())) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_009, "Message [" + messageId + "] is in final state [" + userMessageLog.getMessageStatus().name() + "]");
        }

        return userMessageLog;
    }

    protected UserMessageLog getNonDeletedUserMessageLog(String messageId, MSHRole mshRole) {
        UserMessageLog userMessageLog = userMessageLogService.findByMessageId(messageId, mshRole);
        if (userMessageLog == null) {
            throw new MessageNotFoundException(messageId);
        }

        if (userMessageLog.getDeleted() != null) {
            throw new UserMessageException(DomibusCoreErrorCode.DOM_009, "Message [" + messageId + "] in state [" + userMessageLog.getMessageStatus().name() + "] is already deleted. Delete time: [" + userMessageLog.getDeleted() + "]", null);
        }

        return userMessageLog;
    }

    @Transactional
    @Override
    public List<String> deleteMessagesNotInFinalStatusDuringPeriod(Long start, Long end, String originalUser) {
        final List<UserMessageLogDto> messagesToDelete = userMessageLogService.findMessagesToDeleteNotInFinalStatus(originalUser, start, end);
        if (CollectionUtils.isEmpty(messagesToDelete)) {
            LOG.debug("Cannot find messages to delete not in final status [{}] using start ID_PK date-hour [{}], end ID_PK date-hour [{}] and final recipient [{}]", messagesToDelete, start, end, originalUser);
            return Collections.emptyList();
        }
        LOG.debug("Found messages to delete not in final status [{}] using start ID_PK date-hour [{}], end ID_PK date-hour [{}] and final recipient [{}]", messagesToDelete, start, end, originalUser);

        final List<String> deletedMessages = new ArrayList<>();
        for (UserMessageLogDto message : messagesToDelete) {
            try {
                deleteMessage(message.getMessageId(), message.getMshRole());
                deletedMessages.add(message.getMessageId());
            } catch (Exception e) {
                LOG.error("Failed to delete message [{}] [{}]", e, message.getMessageId(), message.getMshRole());
            }
        }

        LOG.debug("Deleted messages not in final status [{}] using start ID_PK date-hour [{}], end ID_PK date-hour [{}] and final recipient [{}]", deletedMessages, start, end, originalUser);

        return deletedMessages;
    }

    @Override
    public List<String> deleteMessagesInFinalStatusDuringPeriod(Long start, Long end, String originalUser) {
        final List<UserMessageLogDto> messagesToDelete = userMessageLogService.findMessagesToDeleteInFinalStatus(originalUser, start, end);
        if (CollectionUtils.isEmpty(messagesToDelete)) {
            LOG.debug("Cannot find messages to delete in final status [{}] using start ID_PK date-hour [{}], end ID_PK date-hour [{}] and final recipient [{}]", messagesToDelete, start, end, originalUser);
            return Collections.emptyList();
        }
        LOG.debug("Found messages to delete in final status [{}] using start ID_PK date-hour [{}], end ID_PK date-hour [{}] and final recipient [{}]", messagesToDelete, start, end, originalUser);

        final List<String> deletedMessages = new ArrayList<>();
        for (UserMessageLogDto uml : messagesToDelete) {
            new TransactionTemplate(transactionManager).execute(new TransactionCallbackWithoutResult() {
                protected void doInTransactionWithoutResult(TransactionStatus status) {
                    try {
                        final UserMessageLog userMessageLog = userMessageLogService.findByMessageIdSafely(uml.getMessageId(), uml.getMshRole());
                        findAndSetFinalStatusMessageAsDeleted(userMessageLog);
                        deletedMessages.add(uml.getMessageId());
                    } catch (Exception e) {
                        LOG.error("Failed to delete message [" + uml.getMessageId() + "]", e);
                    }
                }
            });
        }

        LOG.debug("Deleted messages in final status [{}] using start ID_PK date-hour [{}], end ID_PK date-hour [{}] and final recipient [{}]", deletedMessages, start, end, originalUser);

        return deletedMessages;
    }

    @Override
    @MDCKey({DomibusLogger.MDC_MESSAGE_ID, DomibusLogger.MDC_MESSAGE_ENTITY_ID, DomibusLogger.MDC_MESSAGE_ROLE})
    @Transactional
    public void deleteMessage(String messageId, MSHRole mshRole) {
        LOG.debug("Deleting message [{}]", messageId);

        //add messageId to MDC map
        final UserMessageLog userMessageLog = userMessageLogService.findByMessageIdSafely(messageId, mshRole);
        addMessageIdToMDC(messageId, userMessageLog.getEntityId());
        final SignalMessage signalMessage = signalMessageDao.findByUserMessageIdWithUserMessage(messageId, mshRole);
        final UserMessage userMessage = getUserMessage(messageId, signalMessage, userMessageLog);
        notifyMessageDeletedAndClearPayload(userMessageLog, userMessage);
        if (MessageStatus.ACKNOWLEDGED != userMessageLog.getMessageStatus() &&
                MessageStatus.ACKNOWLEDGED_WITH_WARNING != userMessageLog.getMessageStatus()) {
            userMessageLogService.setMessageAsDeleted(userMessage, userMessageLog);
        }

        userMessageLogService.setSignalMessageAsDeleted(signalMessage);
    }

    protected void findAndSetFinalStatusMessageAsDeleted(UserMessageLog userMessageLog) {
        String messageId = userMessageLog.getUserMessage().getMessageId();
        Long entityId = userMessageLog.getUserMessage().getEntityId();
        MSHRole mshRole = userMessageLog.getUserMessage().getMshRole().getRole();
        LOG.debug("Deleting message in final status [{}]", messageId);
        addMessageIdToMDC(messageId, entityId);

        final SignalMessage signalMessage = signalMessageDao.findByUserMessageIdWithUserMessage(messageId, mshRole);
        final UserMessage userMessage = getUserMessage(messageId, signalMessage, userMessageLog);
        notifyMessageDeletedAndClearPayload(userMessageLog, userMessage);
        userMessageLogService.setMessageAsDeleted(userMessage, userMessageLog);
        userMessageLogService.setSignalMessageAsDeleted(signalMessage);

        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ID);
        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID);
    }

    protected void addMessageIdToMDC(String messageId, Long entityId) {
        //add messageId to MDC map
        if (isNotBlank(messageId)) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, messageId);
        }
        if (entityId != null) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID, String.valueOf(entityId));
        }
    }

    protected UserMessage getUserMessage(String messageId, SignalMessage signalMessage, UserMessageLog userMessageLog) {
        final UserMessage userMessage;
        if (signalMessage == null) {
            LOG.debug("No signalMessage is present for [{}]", messageId);
            userMessage = userMessageLog.getUserMessage();
        } else {
            userMessage = signalMessage.getUserMessage();
        }
        return userMessage;
    }

    private void notifyMessageDeletedAndClearPayload(UserMessageLog userMessageLog, UserMessage userMessage) {
        LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, userMessage.getMessageId());
        LOG.putMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID, String.valueOf(userMessage.getEntityId()));

        Boolean asyncNotificationOverride = userMessageLog.getAsyncNotificationOverride();
        backendNotificationService.notifyMessageDeleted(userMessage, userMessageLog, asyncNotificationOverride, ONLY_PAYLOAD);

        partInfoService.clearPayloadData(userMessage.getEntityId());
        userMessageLog.setDeleted(new Date());

        clearMDCForMessage();
    }

    public void checkCanGetMessageContent(String messageId, MSHRole mshRole) {
        UserMessageLog message = userMessageLogService.findByMessageId(messageId, mshRole);
        if (message == null) {
            throw new MessagingException("No message found for message id: " + messageId, null);
        }
        if (message.getDeleted() != null) {
            LOG.info("Could not find message content for message: [{}]", messageId);
            throw new MessagingException("Message content is no longer available for message id: " + messageId, null);
        }

        Long contentLength = partInfoService.findPartInfoTotalLength(message.getEntityId());
        int maxDownLoadSize = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGE_DOWNLOAD_MAX_SIZE);
        if (contentLength > maxDownLoadSize) {
            LOG.warn("Couldn't download the message. The message size exceeds maximum download size limit: " + maxDownLoadSize);
            throw new MessagingException("The message size exceeds maximum download size limit: " + maxDownLoadSize, null);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getMessageAsBytes(String messageId, MSHRole mshRole) throws MessageNotFoundException {
        UserMessage userMessage = getUserMessageById(messageId, mshRole);
        auditService.addMessageDownloadedAudit(messageId, mshRole);
        final List<PartInfo> partInfoList = partInfoService.findPartInfo(userMessage);
        return messageToBytes(userMessage, partInfoList);
    }

    @Override
    public byte[] getMessageWithAttachmentsAsZip(String messageId, MSHRole mshRole) throws MessageNotFoundException, IOException {
        checkCanGetMessageContent(messageId, mshRole);
        Map<String, InputStream> message = getMessageContentWithAttachments(messageId, mshRole);
        auditService.addMessageDownloadedAudit(messageId, mshRole);
        return zipFiles(message);
    }

    @Override
    public byte[] getMessageEnvelopesAsZip(String messageId, MSHRole mshRole) {
        Map<String, InputStream> envelopes = nonRepudiationService.getMessageEnvelopes(messageId, mshRole);
        if (envelopes.isEmpty()) {
            LOG.debug("Could not find message envelopes with id [{}].", messageId);
            return new byte[0];
        }
        try {
            return zipFiles(envelopes);
        } catch (IOException e) {
            LOG.warn("Could not zip message envelopes with id [{}] and role [{}].", messageId, mshRole);
            return new byte[0];
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String getUserMessageEnvelope(String userMessageId, MSHRole mshRole) {
        return nonRepudiationService.getUserMessageEnvelope(userMessageId, mshRole);
    }

    @Override
    @Transactional(readOnly = true)
    public String getSignalMessageEnvelope(String userMessageId, MSHRole mshRole) {
        return nonRepudiationService.getSignalMessageEnvelope(userMessageId, mshRole);
    }

    @Override
    @Transactional
    public UserMessage getByMessageId(String messageId) {
        final UserMessage userMessage = userMessageDao.findByMessageId(messageId);
        if (userMessage == null) {
            throw new MessageNotFoundException(messageId);
        }
        return userMessage;
    }

    @Override
    @Transactional(noRollbackFor = {MessageNotFoundException.class})
    public UserMessage getByMessageId(String messageId, MSHRole mshRole) throws MessageNotFoundException {
        final UserMessage userMessage = userMessageDao.findByMessageId(messageId, mshRole);
        if (userMessage == null) {
            throw new MessageNotFoundException(messageId, mshRole);
        }
        return userMessage;
    }

    @Override
    @Transactional
    public UserMessage getByMessageEntityId(long messageEntityId) throws MessageNotFoundException {
        final UserMessage userMessage = userMessageDao.findByEntityId(messageEntityId);
        if (userMessage == null) {
            throw new MessageNotFoundException(messageEntityId);
        }
        return userMessage;
    }

    protected Map<String, InputStream> getMessageContentWithAttachments(String messageId, MSHRole mshRole) throws MessageNotFoundException {
        UserMessage userMessage = getUserMessageById(messageId, mshRole);

        Map<String, InputStream> result = new HashMap<>();
        final List<PartInfo> partInfos = partInfoService.findPartInfo(userMessage);
        InputStream messageStream = messageToStream(userMessage, partInfos);
        result.put("message.xml", messageStream);

        if (CollectionUtils.isEmpty(partInfos)) {
            LOG.info("No payload info found for message with id [{}]", messageId);
            return result;
        }

        for (PartInfo pInfo : partInfos) {
            if (pInfo.getPayloadDatahandler() == null) {
                try {
                    messageStream.close();
                } catch (IOException e) {
                    LOG.debug("Error encountered while trying to close the message input stream.", e);
                }
                throw new MessagingException("Could not find attachment for [" + pInfo.getHref() + "]", null);
            }
            try {
                String fileName = domibusStringUtil.sanitizeFileName(getPayloadName(pInfo));
                InputStream inputStream = pInfo.getPayloadDatahandler().getInputStream();
                if (isCompressedFile(pInfo)) {
                    LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_PAYLOAD_DECOMPRESSION, pInfo.getHref());
                    inputStream = new GZIPInputStream(inputStream);
                }
                result.put(fileName, inputStream);
            } catch (IOException e) {
                throw new MessagingException("Error getting input stream for attachment [" + pInfo.getHref() + "]", e);
            }
        }

        auditService.addMessageDownloadedAudit(messageId, mshRole);

        return result;
    }

    protected UserMessage getUserMessageById(String messageId, MSHRole mshRole) throws MessageNotFoundException {
        UserMessage userMessage = userMessageDao.findByMessageId(messageId, mshRole);
        if (userMessage == null) {
            throw new MessageNotFoundException(messageId);
        }

        return userMessage;
    }

    protected InputStream messageToStream(UserMessage userMessage, List<PartInfo> partInfoList) {
        return new ByteArrayInputStream(messageToBytes(userMessage, partInfoList));
    }

    protected byte[] messageToBytes(UserMessage userMessage, List<PartInfo> partInfoList) {
        return messageConverterService.getAsByteArray(userMessage, partInfoList);
    }

    protected String getPayloadName(PartInfo info) {
        if (isBusinessContentAttachmentEnabled()) {
            for (PartProperty property : info.getPartProperties()) {
                if (DOMIBUS_PAYLOAD_BUSINESS_CONTENT_ATTACHMENT.equalsIgnoreCase(property.getName()) && !StringUtils.isEmpty(property.getValue())) {
                    return property.getValue();
                }
            }
        }

        if (StringUtils.isEmpty(info.getHref())) {
            return "bodyload.xml";
        }
        String extension = getPayloadExtension(info);
        String messagePayloadNameWithExtension = info.getHref() + "Payload" + extension;

        if (!info.getHref().contains("cid:")) {
            LOG.warn("PayloadId does not contain \"cid:\" prefix [{}]", info.getHref());
            return messagePayloadNameWithExtension;
        }

        if (CollectionUtils.isNotEmpty(info.getPartProperties())) {
            for (PartProperty property : info.getPartProperties()) {
                if (StringUtils.equals(property.getName(), PAYLOAD_NAME)) {
                    LOG.debug("Payload Name for cid [{}] is [{}]", info.getHref(), property.getName());
                    return property.getValue();
                }
            }
        }

        return messagePayloadNameWithExtension.replace("cid:", "");
    }

    protected String getPayloadExtension(PartInfo info) {
        String extension = "";
        if (CollectionUtils.isNotEmpty(info.getPartProperties())) {
            extension = info.getPartProperties().stream()
                    .filter(property -> MIME_TYPE.equalsIgnoreCase(property.getName()) && property.getValue() != null)
                    .map(PartProperty::getValue)
                    .map(fileServiceUtil::getExtension)
                    .findFirst()
                    .orElse(null);
        }
        if (StringUtils.isBlank(extension)) {
            LOG.warn("Unknown mimetype for cid [{}]", info.getHref());
        }
        LOG.debug("Payload extension for cid [{}] is [{}]", info.getHref(), extension);
        return extension;
    }

    private boolean isCompressedFile(PartInfo info) {
        if (CollectionUtils.isEmpty(info.getPartProperties())) {
            LOG.debug("No PartProperties: default -> no compression");
            return false;
        }
        return info.getPartProperties().stream()
                .anyMatch(partProperty -> MessageConstants.COMPRESSION_PROPERTY_KEY.equalsIgnoreCase(partProperty.getName())
                        && MessageConstants.COMPRESSION_PROPERTY_VALUE.equalsIgnoreCase(partProperty.getValue()));
    }

    protected boolean isBusinessContentAttachmentEnabled() {
        return BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PAYLOAD_BUSINESS_CONTENT_ATTACHMENT_ENABLED));
    }

    private byte[] zipFiles(Map<String, InputStream> message) throws IOException {
        //creating byteArray stream, make it bufferable and passing this buffer to ZipOutputStream
        try (ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
             BufferedOutputStream bufferedOutputStream = new BufferedOutputStream(byteArrayOutputStream);
             ZipOutputStream zipOutputStream = new ZipOutputStream(bufferedOutputStream)) {

            for (Map.Entry<String, InputStream> entry : message.entrySet()) {
                zipOutputStream.putNextEntry(new ZipEntry(entry.getKey()));

                IOUtils.copy(entry.getValue(), zipOutputStream);

                zipOutputStream.closeEntry();
            }

            zipOutputStream.finish();
            zipOutputStream.flush();
            return byteArrayOutputStream.toByteArray();
        }
    }

    private void clearMDCForMessage() {
        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ID);
        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID);
    }

    public static void setMDCContext(UserMessage userMessage) {
        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ID);
        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID);
        LOG.removeMDC(DomibusLogger.MDC_FROM);
        LOG.removeMDC(DomibusLogger.MDC_TO);
        LOG.removeMDC(DomibusLogger.MDC_SERVICE);
        LOG.removeMDC(DomibusLogger.MDC_CONVERSATION_ID);
        LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ROLE);
        LOG.removeMDC(DomibusLogger.MDC_ACTION);

        if (isNotBlank(userMessage.getMessageId())) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, userMessage.getMessageId());
        }
        if (userMessage.getEntityId() != 0L) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID, String.valueOf(userMessage.getEntityId()));
        }
        PartyInfo partyInfo = userMessage.getPartyInfo();
        if (partyInfo != null) {
            LOG.putMDC(DomibusLogger.MDC_FROM, partyInfo.getFromParty());
            LOG.putMDC(DomibusLogger.MDC_TO, partyInfo.getToParty());
        }
        if (userMessage.getService() != null) {
            LOG.putMDC(DomibusLogger.MDC_SERVICE, userMessage.getService().getValue());
        }
        if (userMessage.getConversationId() != null) {
            LOG.putMDC(DomibusLogger.MDC_CONVERSATION_ID, userMessage.getConversationId());
        }
        if (userMessage.getMshRole() != null && userMessage.getMshRole().getRole() != null) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ROLE, userMessage.getMshRole().getRole().name());
        }
        LOG.putMDC(DomibusLogger.MDC_ACTION, userMessage.getActionValue());
    }

}
