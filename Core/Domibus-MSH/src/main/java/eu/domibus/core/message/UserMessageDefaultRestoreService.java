package eu.domibus.core.message;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusDateTimeException;
import eu.domibus.api.message.UserMessageException;
import eu.domibus.api.messaging.MessageNotFoundException;
import eu.domibus.api.model.*;
import eu.domibus.api.usermessage.RestoreFailedMessagesResponse;
import eu.domibus.api.usermessage.UserMessageRestoreService;
import eu.domibus.api.util.DateUtil;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.core.message.resend.MessageResendEntity;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.scheduler.DomibusQuartzStarter;
import eu.domibus.api.property.DomibusPropertyProvider;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MESSAGE_RESEND_MAX_MESSAGE_COUNT;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.quartz.SchedulerException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneOffset;
import java.util.*;

import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_RESTORED_FAILED;
import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_RESTORED_SUCCESS;
import static eu.domibus.web.rest.MessageLogResource.DEFAULT_MESSAGES_SEARCH_INTERVAL_IN_MINUTES;

/**
 * This service class is responsible for the restore of failed messages.
 *
 * @author Soumya
 * @since 4.2.2
 */

@Service
public class UserMessageDefaultRestoreService implements UserMessageRestoreService {

    public static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageDefaultRestoreService.class);

    private final MessageExchangeService messageExchangeService;

    private final UserMessageLogDefaultService userMessageLogDefaultService;

    private final PModeProvider pModeProvider;

    private final PullMessageService pullMessageService;

    private final UserMessageDefaultService userMessageService;

    private final AuditService auditService;

    private final UserMessageRestoreDao userMessageRestoreDao;

    private final DomibusQuartzStarter domibusQuartzStarter;

    private final MessagesLogService messagesLogService;

    private final UserMessageLogDao userMessageLogDao;

    private final DateUtil dateUtil;

    private final DomibusPropertyProvider domibusPropertyProvider;



    public UserMessageDefaultRestoreService(MessageExchangeService messageExchangeService, UserMessageLogDefaultService userMessageLogDefaultService,
                                            PModeProvider pModeProvider, PullMessageService pullMessageService, UserMessageDefaultService userMessageService,
                                            AuditService auditService, UserMessageRestoreDao userMessageRestoreDao, DomibusQuartzStarter domibusQuartzStarter,
                                            MessagesLogService messagesLogService, UserMessageLogDao userMessageLogDao, DateUtil dateUtil,
                                            DomibusPropertyProvider domibusPropertyProvider) {
        this.messageExchangeService = messageExchangeService;
        this.userMessageLogDefaultService = userMessageLogDefaultService;
        this.pModeProvider = pModeProvider;
        this.pullMessageService = pullMessageService;
        this.userMessageService = userMessageService;
        this.auditService = auditService;
        this.userMessageRestoreDao = userMessageRestoreDao;
        this.domibusQuartzStarter = domibusQuartzStarter;
        this.messagesLogService = messagesLogService;
        this.userMessageLogDao = userMessageLogDao;
        this.dateUtil = dateUtil;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }


    @Transactional
    @Override
    public void restoreFailedMessage(String messageId) {
        final UserMessageLog userMessageLog = userMessageService.getFailedMessage(messageId);
        restoreFailedMessage(userMessageLog);
    }

    @Transactional
    @Override
    public boolean restoreAndDeleteFromMessagesToSend(Long entityId) {
        boolean restored = false;
        try {
            final UserMessageLog userMessageLog = userMessageLogDao.findByEntityId(entityId);
            if (userMessageLog.getMessageStatus() == MessageStatus.SEND_FAILURE) {
                LOG.debug("Found message to restore. Starting the restoring process of message with entityId [{}]", entityId);
                restoreFailedMessage(userMessageLog);
                restored = true;
            } else {
                LOG.info("Message with entityId [{}] is not in SEND_FAILURE status but in [{}] status. Skipping the restore.",
                        entityId, userMessageLog.getMessageStatus());
            }
        } finally {
            // remove message from messagesToSend table regardless of outcome
            userMessageRestoreDao.delete(entityId);
        }
        return restored;
    }

    @Override
    public void restoreFailedMessage(UserMessageLog userMessageLog) {
        UserMessage userMessage = userMessageLog.getUserMessage();
        UserMessageDefaultService.setMDCContext(userMessage);
        String messageId = userMessage.getMessageId();
        try {
            LOG.info("Restoring message [{}]-[{}]", messageId, MSHRole.SENDING);
            if (MessageStatus.DELETED == userMessageLog.getMessageStatus() || MessageStatus.ACKNOWLEDGED == userMessageLog.getMessageStatus()) {
                throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Could not restore message [" + messageId + "]. Message status is [" + userMessageLog.getMessageStatus() + "]");
            }
            if (null == userMessageLog.getProcessingType()) {
                throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Could not restore message [" + messageId + "]. Processing type is unknown.");
            }

            // We always keep the same processing type when restoring a failed message.
            // TODO: Change here if we ever need to restore a message to a different processing type - EDELIVERY-14834

            ProcessingType processingType = userMessageLog.getProcessingType();
            final MessageStatusEntity newMessageStatus = messageExchangeService.getMessageStatusForProcessingType(processingType);

            final MessageExchangeConfiguration exchangeConfig;
            try {
                exchangeConfig = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, processingType);
            } catch (EbMS3Exception ebms3Ex) { // the message does not match the PMode anymore
                LOG.businessError(BUS_MESSAGE_RESTORED_FAILED);
                LOG.error("Error restoring user message [{}] to [{}]", messageId, newMessageStatus.getMessageStatus(), ebms3Ex);
                throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Could not restore message [" + messageId + "] to [" + newMessageStatus.getMessageStatus() + "]", ebms3Ex);
            }

            userMessageLogDefaultService.updateUserMessageStatus(userMessage, userMessageLog, newMessageStatus.getMessageStatus());

            final Date currentDate = new Date();
            userMessageLog.setRestored(currentDate);
            userMessageLog.setFailed(null);
            userMessageLog.setNextAttempt(currentDate);

            int newMaxAttempts = userMessageLog.getSendAttemptsMax() + 1;
            LOG.debug("Increasing the max attempts for message [{}] from [{}] to [{}]", messageId, userMessageLog.getSendAttemptsMax(), newMaxAttempts);
            userMessageLog.setSendAttemptsMax(newMaxAttempts);

            userMessageLogDefaultService.update(userMessageLog);

            if (MessageStatus.READY_TO_PULL != newMessageStatus.getMessageStatus()) {
                userMessageService.scheduleSending(userMessage, userMessageLog);
            } else {
                LOG.debug("[restoreFailedMessage]:Message:[{}] add lock", messageId);
                String toPartyIdentifier = userMessage.getPartyInfo().getToParty();
                pullMessageService.addPullMessageLock(userMessage, toPartyIdentifier, pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg()), userMessageLog);
            }
            LOG.businessInfo(BUS_MESSAGE_RESTORED_SUCCESS);
        } finally {
            LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ID);
            LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID);
            LOG.removeMDC(DomibusLogger.MDC_FROM);
            LOG.removeMDC(DomibusLogger.MDC_TO);
            LOG.removeMDC(DomibusLogger.MDC_SERVICE);
            LOG.removeMDC(DomibusLogger.MDC_CONVERSATION_ID);
            LOG.removeMDC(DomibusLogger.MDC_MESSAGE_ROLE);
            LOG.removeMDC(DomibusLogger.MDC_ACTION);
        }
    }

    @Transactional
    @Override
    public void resendEnqueuedFailedOrWaitingMessage(String messageId) {
        LOG.info("Sending message with message id [{}]", messageId);
        final UserMessageLog userMessageLog = userMessageLogDefaultService.findByMessageId(messageId, MSHRole.SENDING);
        if (userMessageLog == null) {
            throw new MessageNotFoundException(messageId);
        }
        switch (userMessageLog.getMessageStatus()) {
            case WAITING_FOR_RETRY: userMessageService.sendWaitingMessage(userMessageLog); break;
            case SEND_ENQUEUED: userMessageService.sendEnqueuedMessage(userMessageLog); break;
            default: restoreFailedMessage(messageId);
        }
        auditService.addMessageResentAudit(messageId);
    }

    @Override // TODO IB SchedulerException is too technical to bubble up at this level, it should be caught at lower levels and rethrown as Domibus exception
    public RestoreFailedMessagesResponse restoreFailedMessagesDuringPeriod(String failedStartDate, String failedEndDate,
                                                                           String fromPartyId, String toPartyId, String processingType,
                                                                           String finalRecipient, String originalUser) {
        HashMap<String, Object> filters = new HashMap<>();

        Date startDate = dateUtil.convertFromLocalDateTime(dateUtil.getLocalDateTime(failedStartDate));
        if (startDate == null) {
            LOG.debug("Failed start date is null. Using default value of [{} minutes ago]", DEFAULT_MESSAGES_SEARCH_INTERVAL_IN_MINUTES);
            startDate = Date.from(java.time.ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(DEFAULT_MESSAGES_SEARCH_INTERVAL_IN_MINUTES).toInstant());
        }
        Date endDate = dateUtil.convertFromLocalDateTime(dateUtil.getLocalDateTime(failedEndDate));
        if (endDate == null) {
            LOG.debug("Failed end date is null. Using current date");
            endDate = Date.from(java.time.ZonedDateTime.now(ZoneOffset.UTC).toInstant());
        }

        if (startDate.getTime() > endDate.getTime()) {
            throw new DomibusDateTimeException(DomibusCoreErrorCode.DOM_007, "'From date' is after 'To date'");
        }

        filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_MESSAGE_STATUS, MessageStatus.SEND_FAILURE);
        filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_MIN_ENTITY_ID, startDate);
        filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_MAX_ENTITY_ID, endDate);
        if (StringUtils.isNotEmpty(fromPartyId)) {
            filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_FROM_PARTY_ID, fromPartyId);
        }
        if (StringUtils.isNotEmpty(toPartyId)) {
            filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_TO_PARTY_ID, toPartyId);
        }
        if (StringUtils.isNotEmpty(processingType)) {
            try {
                filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_PROCESSING_TYPE,
                        eu.domibus.api.model.ProcessingType.valueOf(processingType));
            } catch (IllegalArgumentException ex) {
                LOG.warn("Invalid processing type: {}. Filter will be ignored.", processingType);
                throw new IllegalArgumentException("Invalid processing type: " + processingType, ex);
            }
        }
        filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_FINAL_RECIPIENT, finalRecipient);
        filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_ORIGINAL_SENDER, originalUser);

        return restoreFailedMessagesWithJob(filters, MessageType.USER_MESSAGE);
    }


    @Override
    public RestoreFailedMessagesResponse restoreFailedMessagesWithJob(Map<String, Object> filters, MessageType messageType) {
        LOG.debug("Getting message entity IDs to restore");

        RestoreFailedMessagesResponse response = new RestoreFailedMessagesResponse();
        final int resendMaxCount = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGE_RESEND_MAX_MESSAGE_COUNT);
        response.setMaxLimit(resendMaxCount);

        // we load resendMaxCount + 1 message ids just to check if there are more than resendMaxCount messages
        List<Long> messageEntityIds = messagesLogService.findMessageEntityIds(messageType, filters, resendMaxCount + 1);
        if (messageEntityIds == null || messageEntityIds.isEmpty()) {
            LOG.debug("No failed messages found to resend");
            response.setMessage("No failed messages found to resend.");
            response.setMoreThanMax(false);
            response.setTotalMessagesToResend(0);
            response.setMarkedCount(0);
            response.setFailedCount(0);
            response.setJobTriggered(false);
            return response;
        }

        boolean moreThanMax = messageEntityIds.size() > resendMaxCount;
        response.setMoreThanMax(moreThanMax);
        if (moreThanMax) {
            messageEntityIds.removeLast();
        }

        response.setTotalMessagesToResend(messageEntityIds.size());

        triggerMessageResendJob(messageEntityIds, response);

        if (moreThanMax) {
            response.setMessage("More than " + resendMaxCount + " failed messages found. " + response.getMarkedCount() + " messages marked for resent. Please wait before submitting another resend request.");
        } else {
            response.setMessage(response.getMarkedCount() + " messages marked for resent. Please wait before submitting another resend request.");
        }
        return response;
    }

    protected void triggerMessageResendJob(List<Long> messageEntityIds, RestoreFailedMessagesResponse response) {
        int failedCount = 0;
        int markedForResendCount = 0;
        for (Long entityId : messageEntityIds) {
            try {
                MessageResendEntity messageResendEntity = new MessageResendEntity();
                messageResendEntity.setMessageEntityId(entityId);
                userMessageRestoreDao.create(messageResendEntity);
                markedForResendCount++;
            } catch (Exception ex) {
                LOG.warn("Could not enqueue message [{}] for resending", entityId, ex);
                failedCount++;
            }
        }
        if (failedCount > 0) {
            LOG.info("Failed messages enqueued for restoring. [{}]/[{}] messages could not be enqueued (possibly already enqueued).", failedCount, messageEntityIds.size());
        } else {
            LOG.info("All [{}] failed messages were enqueued for restoring successfully.", messageEntityIds.size());
        }

        response.setMarkedCount(markedForResendCount);
        response.setFailedCount(failedCount);

        try {
            domibusQuartzStarter.triggerMessageResendJob();
            response.setJobTriggered(true);
        } catch (SchedulerException ex) {
            LOG.error("Could not trigger message resend job", ex);
            response.setJobTriggered(false);
        }
    }
}
