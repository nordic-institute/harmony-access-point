package eu.domibus.core.message;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusDateTimeException;
import eu.domibus.api.message.UserMessageException;
import eu.domibus.api.messaging.MessageNotFoundException;
import eu.domibus.api.model.*;
import eu.domibus.api.pmode.PModeService;
import eu.domibus.api.pmode.PModeServiceHelper;
import eu.domibus.api.pmode.domain.LegConfiguration;
import eu.domibus.api.usermessage.UserMessageRestoreService;
import eu.domibus.api.util.DateUtil;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.core.message.resend.MessageResendEntity;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.scheduler.DomibusQuartzStarter;
import eu.domibus.api.property.DomibusPropertyProvider;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MESSAGE_RESEND_MAX_COUNT;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.quartz.SchedulerException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.ZoneOffset;
import java.util.*;

import java.util.function.BooleanSupplier;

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

    private final PModeService pModeService;

    private final PModeServiceHelper pModeServiceHelper;

    private final UserMessageDefaultService userMessageService;

    private final UserMessageDao userMessageDao;

    private final AuditService auditService;

    private final UserMessageRestoreDao userMessageRestoreDao;

    private final DomibusQuartzStarter domibusQuartzStarter;

    private final PlatformTransactionManager transactionManager;

    private final MessagesLogService messagesLogService;

    private final UserMessageLogDao userMessageLogDao;

    private final DateUtil dateUtil;

    private final DomibusPropertyProvider domibusPropertyProvider;

    public UserMessageDefaultRestoreService(MessageExchangeService messageExchangeService, UserMessageLogDefaultService userMessageLogDefaultService,
                                            PModeProvider pModeProvider, PullMessageService pullMessageService,
                                            PModeService pModeService, PModeServiceHelper pModeServiceHelper, UserMessageDefaultService userMessageService,
                                            UserMessageDao userMessageDao, AuditService auditService, UserMessageRestoreDao userMessageRestoreDao,
                                            DomibusQuartzStarter domibusQuartzStarter, PlatformTransactionManager transactionManager,
                                            MessagesLogService messagesLogService, UserMessageLogDao userMessageLogDao, DateUtil dateUtil,
                                            DomibusPropertyProvider domibusPropertyProvider) {
        this.messageExchangeService = messageExchangeService;
        this.userMessageLogDefaultService = userMessageLogDefaultService;
        this.pModeProvider = pModeProvider;
        this.pullMessageService = pullMessageService;
        this.pModeService = pModeService;
        this.pModeServiceHelper = pModeServiceHelper;
        this.userMessageService = userMessageService;
        this.userMessageDao = userMessageDao;
        this.auditService = auditService;
        this.userMessageRestoreDao = userMessageRestoreDao;
        this.domibusQuartzStarter = domibusQuartzStarter;
        this.transactionManager = transactionManager;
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

    protected Integer getMaxAttemptsConfiguration(final String legName) {
        final LegConfiguration legConfiguration = pModeService.getLegConfiguration(legName);
        Integer result = 1;
        if (legConfiguration == null) {
            LOG.warn("Could not get the leg configuration for leg with name [{}]. Using the default maxAttempts configuration [{}]", legName, result);
        } else {
            result = pModeServiceHelper.getMaxAttempts(legConfiguration);
        }
        return result;
    }

    protected Integer computeNewMaxAttempts(final UserMessageLog userMessageLog, final String legName) {
        Integer maxAttemptsConfiguration = getMaxAttemptsConfiguration(legName);
        // always increase maxAttempts (even when not reached by sendAttempts)
        return userMessageLog.getSendAttemptsMax() + maxAttemptsConfiguration + 1; // max retries plus initial reattempt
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

    @Override
    public String restoreFailedMessagesDuringPeriod(String failedStartDate, String failedEndDate, String finalRecipient, String originalUser) throws SchedulerException {
        HashMap<String, Object> filters = new HashMap<>();

        Date startDate = dateUtil.fromString(failedStartDate);
        if (startDate == null) {
            LOG.debug("Failed start date is null. Using default value of [{} minutes ago]", DEFAULT_MESSAGES_SEARCH_INTERVAL_IN_MINUTES);
            startDate = Date.from(java.time.ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(DEFAULT_MESSAGES_SEARCH_INTERVAL_IN_MINUTES).toInstant());
        }
        Date endDate = dateUtil.fromString(failedEndDate);
        if (endDate == null) {
            LOG.debug("Failed end date is null. Using current date");
            endDate = Date.from(java.time.ZonedDateTime.now(ZoneOffset.UTC).toInstant());
        }

        if (startDate.getTime() > endDate.getTime()) {
            throw new DomibusDateTimeException(DomibusCoreErrorCode.DOM_007, "'From date' is after 'To date'");
        }

        filters.put(eu.domibus.web.rest.MessageLogResource.PROPERTY_MESSAGE_STATUS, MessageStatus.SEND_FAILURE);
        filters.put(eu.domibus.core.message.MessageLogInfoFilter.MIN_ENTITY_ID, startDate);
        filters.put(eu.domibus.core.message.MessageLogInfoFilter.MAX_ENTITY_ID, endDate);
        filters.put(eu.domibus.core.message.MessageLogInfoFilter.FINAL_RECIPIENT, finalRecipient);
        filters.put(eu.domibus.core.message.MessageLogInfoFilter.ORIGINAL_SENDER, originalUser);

        return restoreFailedMessagesWithJob(filters, MessageType.USER_MESSAGE);
    }


    @Override
    public String restoreFailedMessagesWithJob(Map<String, Object> filters, MessageType messageType) throws SchedulerException {
        LOG.debug("Getting message entity IDs to restore");

        final int resendMaxCount = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGE_RESEND_MAX_COUNT);

        // we load resendMaxCount + 1 message ids just to check if there are more than resendMaxCount messages
        List<Long> messageEntityIds = messagesLogService.findMessageEntityIds(messageType, filters, resendMaxCount + 1);
        if (messageEntityIds == null || messageEntityIds.isEmpty()) {
            LOG.debug("No failed messages found to resend");
            return "No failed messages found to resend.";
        }

        boolean moreThanMax = messageEntityIds.size() > resendMaxCount;
        if (moreThanMax) {
            messageEntityIds.removeLast();
        }

        int markedForResendCount = triggerMessageResendJob(messageEntityIds);

        if (moreThanMax) {
            return "More than " + resendMaxCount + " failed messages found. " + markedForResendCount + " messages marked for resent. Please wait before submitting another resend request.";
        }
        return markedForResendCount + " messages marked for resent. Please wait before submitting another resend request.";
    }

    protected int triggerMessageResendJob(List<Long> messageEntityIds) throws SchedulerException {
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

        domibusQuartzStarter.triggerMessageResendJob();

        return markedForResendCount;
    }

    @Override
    public void restoreFailedMessages(List<String> messageIds) {
        for (String messageId : messageIds) {
            LOG.debug("Message Id's selected to restore [{}]", messageId);
            try {
                new TransactionTemplate(transactionManager).execute(new TransactionCallbackWithoutResult() {
                    @SuppressWarnings("squid:S2229")
                    //we can ignore the Sonar check here because the transaction is created by TransactionTemplate
                    protected void doInTransactionWithoutResult(TransactionStatus status) {
                        restoreFailedMessage(messageId);
                    }
                });
            } catch (Exception e) {
                LOG.error("Failed to restore message [" + messageId + "]", e);
            }
        }
    }

    @Override
    public void findAndRestoreFailedMessages(BooleanSupplier shouldStop) {
        List<Long> entityIds = userMessageRestoreDao.findAllMessagesToRestore();
        if (CollectionUtils.isEmpty(entityIds)) {
            return;
        }

        LOG.info("Found [{}] failed messages to restore", entityIds.size());
        int failedCount = 0;
        int restoredCount = 0;
        for (Long entityId : entityIds) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Find and restore failed messages needs to stop now.");
                break;
            }

            LOG.debug("Found message to restore. Starting the restoring process of message with entityId [{}]", entityId);
            try {
                new TransactionTemplate(transactionManager).execute(new TransactionCallbackWithoutResult() {
                    @SuppressWarnings("squid:S2229")
                    //we can ignore the Sonar check here because the transaction is created by TransactionTemplate
                    protected void doInTransactionWithoutResult(TransactionStatus status) {
                        final UserMessageLog userMessageLog = userMessageLogDao.findByEntityId(entityId);
                        if (userMessageLog.getMessageStatus() == MessageStatus.SEND_FAILURE) {
                            restoreFailedMessage(userMessageLog);
                        } else {
                            LOG.info("Message with entityId [{}] is not in SEND_FAILURE status but in [{}] status. Skipping the restore.",
                                    entityId, userMessageLog.getMessageStatus());
                        }

                        userMessageRestoreDao.delete(entityId);
                    }
                });
                restoredCount++;
            } catch (Exception e) {
                LOG.error("Failed to restore message [" + entityId + "]", e);
                failedCount++;
            }
        }
        LOG.info("Restoring process of failed messages completed. [{}]/[{}] messages were restored. [{}]/[{}] messages could not be restored",
                restoredCount, entityIds.size(), failedCount, entityIds.size());
    }
}
