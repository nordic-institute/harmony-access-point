package eu.domibus.core.ebms3.sender.retry;

import eu.domibus.api.model.*;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.TsidUtil;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.UserMessageDefaultService;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.pull.MessagingLock;
import eu.domibus.core.message.pull.MessagingLockDao;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.MDCKey;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.BooleanSupplier;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.logging.DomibusLogger.*;
import static eu.domibus.logging.DomibusLogger.MDC_CONVERSATION_ID;

/**
 * @author Christian Koch, Stefan Mueller
 * @author Cosmin Baciu
 * @author Catalin Enache
 */
@Service
public class RetryDefaultService implements RetryService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(RetryDefaultService.class);

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    UserMessageDefaultService userMessageService;

    @Autowired
    private UserMessageLogDao userMessageLogDao;

    @Autowired
    private PullMessageService pullMessageService;

    @Autowired
    private MessagingLockDao messagingLockDao;

    @Autowired
    PModeProvider pModeProvider;

    @Autowired
    UpdateRetryLoggingService updateRetryLoggingService;

    @Autowired
    TsidUtil tsidUtil;

    @Autowired
    DateUtil dateUtil;

    /**
     * Tries to enqueue a message to be retried.
     *
     * @param messageEntityId The id_pk to be enqueued for retrial
     * @return true if the message was successfully enqueued, false otherwise
     */
    @Override
    @Transactional
    @MDCKey({MDC_MESSAGE_ID, MDC_MESSAGE_ROLE, MDC_MESSAGE_ENTITY_ID, MDC_FROM, MDC_TO, MDC_SERVICE, MDC_ACTION, MDC_CONVERSATION_ID})
    public boolean enqueueMessage(long messageEntityId) {
        try {
            return doEnqueueMessage(messageEntityId);
        } catch (RuntimeException e) {
            LOG.warn("Could not enqueue message with entityId [{}]", messageEntityId, e);
            return false;
        }
    }

    /**
     * Tries to enqueue a message to be retried.
     * @param messageEntityId The message entity id to be enqueued for retrial
     */
    protected boolean doEnqueueMessage(long messageEntityId) {
        LOG.trace("Enqueueing message for retrial with entityId [{}]", messageEntityId);

        final UserMessage userMessage = userMessageService.getMessageEntity(messageEntityId);
        UserMessageDefaultService.setMDCContext(userMessage);
        if(userMessage.isSourceMessage()) {
            LOG.debug("Source message [{}] not scheduled for retry.", userMessage.getMessageId());
            return false;
        }
        LOG.trace("Enqueueing message for retrial [{}]", userMessage.getMessageId());
        final UserMessageLog userMessageLog = userMessageLogDao.findByEntityId(messageEntityId);
        if (userMessageLog.getMessageStatus() != MessageStatus.WAITING_FOR_RETRY && userMessageLog.getMessageStatus() != MessageStatus.SEND_ENQUEUED) {
            LOG.debug("Message [{}] not scheduled for retry, current status is [{}]", userMessage.getMessageId(), userMessageLog.getMessageStatus());
            return false;
        }
        if (userMessageLog.getScheduled() != null) {
            LOG.warn("Message [{}] with entity id [{}] was already scheduled on [{}], it will not be enqueued again.",
                    userMessage.getMessageId(), messageEntityId, userMessageLog.getScheduled());
            return false;
        }

        final LegConfiguration legConfiguration = getLegConfiguration(userMessage, userMessageLog);

        boolean invalidConfig = updateRetryLoggingService.failIfInvalidConfig(userMessage, userMessageLog, legConfiguration);
        if (invalidConfig) {
            LOG.warn("Message was not enqueued: invalid LegConfiguration for message [{}]", userMessage.getMessageId());
            return false;
        }

        boolean setAsExpired = updateRetryLoggingService.failIfExpired(userMessage, userMessageLog, legConfiguration);
        if (setAsExpired) {
            LOG.debug("Message [{}] was marked as expired", userMessage.getMessageId());
            return false;
        }
        userMessageService.scheduleSending(userMessage, userMessageLog);
        return true;
    }

    private LegConfiguration getLegConfiguration(UserMessage userMessage, UserMessageLog userMessageLog) {
        try {
            MessageExchangeConfiguration exchangeConfig = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, userMessageLog.getProcessingType());
            LOG.debug("Message exchange configuration found : [{}]", exchangeConfig);
            return pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
        } catch (EbMS3Exception e) {
            LOG.debug("PMode key not found for message: [{}]", userMessage.getMessageId(), e);
            return null;
        }
    }

    @Override
    @Transactional 
    public List<Long> getMessagesNotAlreadyScheduled() {
        List<Long> result = new ArrayList<>();

        int maxRetryTimeout = pModeProvider.getMaxRetryTimeout(ProcessingType.PUSH);
        int retryTimeoutDelay = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MSH_RETRY_TIMEOUT_DELAY);

        LOG.trace("maxRetryTimeout [{}] retryTimeoutDelay [{}]", maxRetryTimeout, retryTimeoutDelay);

        int timeOutMin = maxRetryTimeout + retryTimeoutDelay; // total delay interval in minutes
        long minEntityId = tsidUtil.createMinEntityId(timeOutMin);
        long maxEntityId = tsidUtil.getCurrentTimeMaxEntityId();

        int maxMessageCount = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MSH_RETRY_MAX_MESSAGE_COUNT);
        LOG.trace("minEntityId [{}], maxEntityId [{}], maxMessageCount [{}]", minEntityId, maxEntityId, maxMessageCount);
        final List<Long> messageEntityIdsToSend = userMessageLogDao.findRetryMessages(minEntityId, maxEntityId, maxMessageCount);
        if (messageEntityIdsToSend.isEmpty()) {
            LOG.trace("No message found to be retried between [{}] and [{}]", minEntityId, maxEntityId);
            return result;
        }

        LOG.trace("Found messages to be retried [{}]", messageEntityIdsToSend);
        if (messageEntityIdsToSend.size() > 100) {
            LOG.info("Found [{}] messages to retry between [{}] and [{}] for a max retry timeout of [{}] min and a delay of [{}] min", messageEntityIdsToSend.size(), minEntityId, maxEntityId, maxRetryTimeout, retryTimeoutDelay);
        }

        return messageEntityIdsToSend;
    }

    /**
     * Method called by job to reset waiting_for_receipt messages into ready to pull.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Timer(clazz = RetryDefaultService.class, value = "pull_messages_reset")
    @Counter(clazz = RetryDefaultService.class, value = "pull_messages_reset")
    public void resetWaitingForReceiptPullMessages(BooleanSupplier shouldStop) {
        int maxCount = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGES_WAITING_RECEIPT_MAX_COUNT);
        final int receiptTimeoutInMinutes = domibusPropertyProvider.getIntegerProperty(DOMIBUS_PULL_RECEIPT_TIMEOUT);
        final Date olderThan = dateUtil.getDateMinutesAgo(receiptTimeoutInMinutes);
        final List<MessagingLock> messagesToReset = messagingLockDao.findWaitingForReceipt(olderThan, maxCount);
        if (messagesToReset.isEmpty()) {
            LOG.trace("No messages to reset in waiting for receipt state (older than [{}] minutes)", receiptTimeoutInMinutes);
            return;
        }
        LOG.info("Resetting [{}] messages in waiting for receipt state (older than [{}] minutes)", messagesToReset.size(), receiptTimeoutInMinutes);
        for (MessagingLock messagingLock : messagesToReset) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Reset waiting for receipt pull messages needs to stop now.");
                break;
            }

            pullMessageService.resetMessageInWaitingForReceiptState(messagingLock.getMessageId());
        }
    }


    /**
     * Method called by job to expire messages that could not be delivered in the configured time range.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Timer(clazz = RetryDefaultService.class, value = "pull_messages_expire")
    @Counter(clazz = RetryDefaultService.class, value = "pull_messages_expire")
    public void bulkExpirePullMessages(BooleanSupplier shouldStop) {
        int maxCount = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGES_STALED_MAX_COUNT);

        final List<MessagingLock> expiredMessages = messagingLockDao.findStaledMessages(maxCount);
        LOG.trace("Delete expired pull message");
        for (MessagingLock staledMessage : expiredMessages) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Bulk expire pull messages needs to stop now.");
                break;
            }

            pullMessageService.expireMessage(staledMessage.getMessageId(), MSHRole.SENDING);
        }
    }

    /**
     * Method called by job to delete messages marked as failed.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Timer(clazz = RetryDefaultService.class, value = "pull_messages_delete")
    @Counter(clazz = RetryDefaultService.class, value = "pull_messages_delete")
    public void bulkDeletePullMessages(BooleanSupplier shouldStop) {
        int maxCount = domibusPropertyProvider.getIntegerProperty(DOMIBUS_MESSAGES_FAILED_MAX_COUNT);

        final List<MessagingLock> deletedLocks = messagingLockDao.findDeletedMessages(maxCount);
        LOG.trace("Delete unnecessary locks");
        for (MessagingLock deletedLock : deletedLocks) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Bulk delete pull messages needs to stop now.");
                break;
            }

            pullMessageService.deleteInNewTransaction(deletedLock.getMessageId());
        }
    }
    
}
