package eu.domibus.core.message;

import eu.domibus.api.model.*;
import eu.domibus.api.usermessage.UserMessageLogService;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.alerts.service.EventService;
import eu.domibus.core.message.dictionary.MshRoleDao;
import eu.domibus.core.message.dictionary.NotificationStatusDao;
import eu.domibus.core.message.signal.SignalMessageLogDao;
import eu.domibus.core.plugin.notification.BackendNotificationService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import static eu.domibus.logging.DomibusLogger.MDC_MESSAGE_ENTITY_ID;
import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
@Service
public class UserMessageLogDefaultService implements UserMessageLogService {

    public static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageLogDefaultService.class);

    protected final UserMessageLogDao userMessageLogDao;

    protected final SignalMessageLogDao signalMessageLogDao;

    protected final BackendNotificationService backendNotificationService;

    protected final MessageStatusDao messageStatusDao;

    protected final MshRoleDao mshRoleDao;

    protected final NotificationStatusDao notificationStatusDao;

    protected final EventService eventService;

    public UserMessageLogDefaultService(UserMessageLogDao userMessageLogDao, SignalMessageLogDao signalMessageLogDao,
                                        BackendNotificationService backendNotificationService, MessageStatusDao messageStatusDao, MshRoleDao mshRoleDao,
                                        NotificationStatusDao notificationStatusDao, EventService eventService) {
        this.userMessageLogDao = userMessageLogDao;
        this.signalMessageLogDao = signalMessageLogDao;
        this.backendNotificationService = backendNotificationService;
        this.messageStatusDao = messageStatusDao;
        this.mshRoleDao = mshRoleDao;
        this.notificationStatusDao = notificationStatusDao;
        this.eventService = eventService;
    }

    public UserMessageLog findById(Long entityId) {
        return userMessageLogDao.findById(entityId);
    }

    private UserMessageLog createUserMessageLog(UserMessage userMessage,
                                                String messageStatus,
                                                String notificationStatus,
                                                String mshRole,
                                                ProcessingType processingType,
                                                Integer maxAttempts,
                                                String backendName,
                                                Boolean asyncNotificationForLeg,
                                                DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        UserMessageLog userMessageLog = new UserMessageLog();
        userMessageLog.setAsyncNotificationOverride(asyncNotificationForLeg);
        userMessageLog.setUserMessage(userMessage);
        final MessageStatusEntity messageStatusEntity = messageStatusDao.findOrCreate(MessageStatus.valueOf(messageStatus));
        userMessageLog.setMessageStatus(messageStatusEntity);

        final MSHRoleEntity mshRoleEntity = mshRoleDao.findOrCreate(MSHRole.valueOf(mshRole));
        userMessageLog.setMshRole(mshRoleEntity);

        final NotificationStatusEntity notificationStatusEntity = notificationStatusDao.findOrCreate(NotificationStatus.valueOf(notificationStatus));
        userMessageLog.setNotificationStatus(notificationStatusEntity);

        userMessageLog.setSendAttemptsMax(maxAttempts);
        userMessageLog.setBackend(backendName);
        userMessageLog.setProcessingType(processingType);
        userMessageLog.setDynamicDiscoveryValueSource(dynamicDiscoveryValueSource);

        if (processingType == null) {
            // we expect to already have the correct processing type set at this point;
            // if not, we'll set it now based on the message status
            // (we can only do this for sending messages; but for receiving messages, the status is RECEIVED for both pull and push use cases)
            if (MSHRole.valueOf(mshRole) == MSHRole.SENDING) {
                if (MessageStatus.READY_TO_PULL != messageStatusEntity.getMessageStatus()) {
                    userMessageLog.setProcessingType(ProcessingType.PUSH);
                } else {
                    userMessageLog.setProcessingType(ProcessingType.PULL);
                }
                LOG.warn("Processing type set to [{}] for message with role [{}] and status [{}]", userMessageLog.getProcessingType(), mshRole, messageStatus);
            } else {
                LOG.warn("Processing type not set for message with role [{}] and status [{}]", mshRole, messageStatus);
            }
        }

        return userMessageLog;
    }

    @Transactional
    public UserMessageLog save(LegConfiguration legConfiguration,
                               UserMessage userMessage,
                               String messageStatus,
                               String notificationStatus,
                               String mshRole,
                               ProcessingType processingType,
                               Integer maxAttempts,
                               String backendName,
                               DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        final MessageStatus status = MessageStatus.valueOf(messageStatus);
        // Builds the user message log
        final UserMessageLog userMessageLog = createUserMessageLog(
                userMessage,
                messageStatus,
                notificationStatus,
                mshRole,
                processingType,
                maxAttempts,
                backendName,
                legConfiguration.isAsyncNotification(),
                dynamicDiscoveryValueSource);
        userMessageLog.setUserMessage(userMessage);

        backendNotificationService.notifyOfMessageStatusChange(userMessage, userMessageLog, status, new Timestamp(System.currentTimeMillis()), legConfiguration.isAsyncNotification());

        userMessageLogDao.create(userMessageLog);
        LOG.putMDC(MDC_MESSAGE_ENTITY_ID, String.valueOf(userMessage.getEntityId()));

        LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_STATUS_INITIAL, "USER_MESSAGE", messageStatus);

        return userMessageLog;
    }

    public void updateUserMessageStatus(final UserMessage userMessage, final UserMessageLog messageLog, final MessageStatus newStatus) {
        updateUserMessageStatus(userMessage, messageLog, newStatus, null);
    }

    public void updateUserMessageStatus(final UserMessage userMessage, final UserMessageLog messageLog, final MessageStatus newStatus, Boolean asyncNotification) {
        LOG.debug("Updating message status to [{}]", newStatus);

        if (!userMessage.isTestMessage()) {
            boolean asyncNotificationOverride = BooleanUtils.isTrue(messageLog.getAsyncNotificationOverride()) ||  BooleanUtils.isTrue(asyncNotification);
            backendNotificationService.notifyOfMessageStatusChange(userMessage, messageLog, newStatus, new Timestamp(System.currentTimeMillis()), asyncNotificationOverride);
        } else {
            eventService.enqueueMonitoringEvent(userMessage.getMessageId(), messageLog.getMshRole().getRole(), messageLog.getMessageStatus(),
                    newStatus, userMessage.getPartyInfo().getFromParty(), userMessage.getPartyInfo().getToParty());
        }
        userMessageLogDao.setMessageStatus(messageLog, newStatus);
    }

    public void setMessageAsDeleted(final UserMessage userMessage, final UserMessageLog messageLog) {
        updateUserMessageStatus(userMessage, messageLog, MessageStatus.DELETED);
    }

    /**
     * Find the {@link SignalMessageLog} and set to {@link MessageStatus#DELETED}
     */
    public boolean setSignalMessageAsDeleted(final SignalMessage signalMessage) {

        if (signalMessage == null) {
            LOG.debug("Could not delete SignalMessage: received SignalMessage is null ");
            return false;
        }
        if (isBlank(signalMessage.getSignalMessageId())) {
            LOG.debug("Could not delete SignalMessage: received messageId is empty [{}",
                    signalMessage
            );
            return false;
        }

        final SignalMessageLog signalMessageLog = signalMessageLogDao.read(signalMessage.getEntityId());
        signalMessageLog.setDeleted(new Date());
        signalMessageLog.setMessageStatus(messageStatusDao.findOrCreate(MessageStatus.DELETED));
        LOG.debug("SignalMessage [{}] was set as DELETED.", signalMessage.getSignalMessageId());
        return true;
    }

    public void setMessageAsDownloaded(UserMessage userMessage, UserMessageLog userMessageLog) {
        updateUserMessageStatus(userMessage, userMessageLog, MessageStatus.DOWNLOADED);
    }

    public void setMessageAsAcknowledged(UserMessage userMessage, UserMessageLog userMessageLog) {
        updateUserMessageStatus(userMessage, userMessageLog, MessageStatus.ACKNOWLEDGED);
    }

    public void setMessageAsAckWithWarnings(UserMessage userMessage, UserMessageLog userMessageLog) {
        updateUserMessageStatus(userMessage, userMessageLog, MessageStatus.ACKNOWLEDGED_WITH_WARNING);
    }

    public void setMessageAsSendFailure(UserMessage userMessage, UserMessageLog userMessageLog) {
        updateUserMessageStatus(userMessage, userMessageLog, MessageStatus.SEND_FAILURE);
    }

    @Override
    @Transactional
    public MessageStatus getMessageStatus(String messageId, MSHRole mshRole) {
        return userMessageLogDao.getMessageStatus(messageId, mshRole);
    }

    @Override
    @Transactional
    public MessageStatus getMessageStatusById(String messageId) {
        return userMessageLogDao.getMessageStatusById(messageId);
    }

    @Override
    @Transactional
    public MessageStatus getMessageStatus(final Long messageEntityId) {
        return userMessageLogDao.getMessageStatus(messageEntityId);
    }

    @Override
    @Transactional
    public UserMessageLog findByMessageId(String messageId, MSHRole mshRole) {
        return userMessageLogDao.findByMessageId(messageId, mshRole);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void updateUserMessagesArchived(List<Long> entityIds) {
        userMessageLogDao.updateArchived(entityIds);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void updateStatusToExported(List<Long> entityIds) {
        userMessageLogDao.updateExported(entityIds);
    }

    public List<String> findFailedMessages(String finalRecipient, String originalUser, Long failedStartDate, Long failedEndDate) {
        return userMessageLogDao.findFailedMessages(finalRecipient, originalUser, failedStartDate, failedEndDate);
    }

    public List<String> findFailedMessages(String finalRecipient, String originalUser) {
        return userMessageLogDao.findFailedMessages(finalRecipient, originalUser);
    }

    public void update(UserMessageLog userMessageLog) {
        userMessageLogDao.update(userMessageLog);
    }

    public void update(List<Long> entityIds, Consumer<List<Long>> updateArchivedBatched) {
        userMessageLogDao.update(entityIds, updateArchivedBatched);
    }

    public List<UserMessageLogDto> findMessagesToDeleteNotInFinalStatus(String originalUser, Long start, Long end) {
        return userMessageLogDao.findMessagesToDeleteNotInFinalStatus(originalUser, start, end);
    }

    public List<UserMessageLogDto> findMessagesToDeleteInFinalStatus(String originalUser, Long start, Long end) {
        return userMessageLogDao.findMessagesToDeleteInFinalStatus(originalUser, start, end);
    }

    public UserMessageLog findByMessageIdSafely(String messageId, MSHRole mshRole) {
        return userMessageLogDao.findByMessageIdSafely(messageId, mshRole);
    }

    public int deleteMessageLogs(List<Long> ids) {
        return userMessageLogDao.deleteMessageLogs(ids);
    }

    public void updateDeletedBatched(List<Long> entityIds) {
        userMessageLogDao.updateDeletedBatched(entityIds);
    }

    public UserMessageLog findByEntityId(Long eid) {
        return userMessageLogDao.findByEntityId(eid);
    }
}
