package eu.domibus.core.message.retention;

import eu.domibus.api.jms.JMSManager;
import eu.domibus.api.jms.JMSMessageBuilder;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.model.DatabasePartition;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.model.UserMessageLogDto;
import eu.domibus.api.payload.PartInfoService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.UserMessageServiceHelper;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.plugin.notification.BackendNotificationService;
import eu.domibus.api.model.UserMessageDeletionDto;
import eu.domibus.core.pmode.provider.RetentionPModeHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import javax.jms.Queue;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.common.MessageDeleteScope.ONLY_PAYLOAD;
import static eu.domibus.jms.spi.InternalJMSConstants.RETENTION_MESSAGE_QUEUE;
import static eu.domibus.messaging.MessageConstants.*;
import static java.util.stream.Collectors.toList;

/**
 * This service class is responsible for the retention and clean up of Domibus messages, including signal messages.
 *
 * @author Cosmin Baciu, Ioana Dragusanu
 * @since 3.0
 */
@Service
public class MessageRetentionDefaultService implements MessageRetentionService {

    public static final String DELETE_TYPE = "DELETE_TYPE";

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageRetentionDefaultService.class);
    public static final String NO_MESSAGE_TO_BE_SCHEDULED_FOR_DELETION = "No message to be scheduled for deletion";

    protected static final String PARTITION_NAME_REGEXP = "SYS_P[0-9]+|P[0-9]+";

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    private RetentionPModeHelper retentionPModeHelper;

    @Autowired
    private UserMessageLogDao userMessageLogDao;

    @Autowired
    private JMSManager jmsManager;

    @Autowired
    @Qualifier(RETENTION_MESSAGE_QUEUE)
    private Queue retentionMessageQueue;

    @Autowired
    private UserMessageDeletionService deletionService;

    @Autowired
    private UserMessageServiceHelper userMessageServiceHelper;

    @Autowired
    protected PartInfoService partInfoService;

    @Autowired
    private BackendNotificationService backendNotificationService;

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    private MessageRetentionPartitionsService retentionPartitionsService;

    @Autowired
    private DatabaseUtil databaseUtil;


    @Override
    public boolean handlesDeletionStrategy(String retentionStrategy) {
        return DeletionStrategy.DEFAULT == DeletionStrategy.valueOf(retentionStrategy);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Timer(clazz = MessageRetentionDefaultService.class, value = "retention_deleteExpiredMessages")
    @Counter(clazz = MessageRetentionDefaultService.class, value = "retention_deleteExpiredMessages")
    public void deleteExpiredMessages() {

        LOG.debug("Calling MessageRetentionDefaultService.deleteExpiredMessages");
        final List<String> mpcs = retentionPModeHelper.getMpcURIList();
        final Integer expiredDownloadedMessagesLimit = domibusPropertyProvider.getIntegerProperty(DOMIBUS_RETENTION_WORKER_MESSAGE_RETENTION_DOWNLOADED_MAX_DELETE);
        final Integer expiredNotDownloadedMessagesLimit = domibusPropertyProvider.getIntegerProperty(DOMIBUS_RETENTION_WORKER_MESSAGE_RETENTION_NOT_DOWNLOADED_MAX_DELETE);
        final Integer expiredSentMessagesLimit = domibusPropertyProvider.getIntegerProperty(DOMIBUS_RETENTION_WORKER_MESSAGE_RETENTION_SENT_MAX_DELETE);
        final Integer expiredPayloadDeletedMessagesLimit = domibusPropertyProvider.getIntegerProperty(DOMIBUS_RETENTION_WORKER_MESSAGE_RETENTION_PAYLOAD_DELETED_MAX_DELETE);

        final boolean eArchiveIsActive = BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_ACTIVE));

        for (final String mpc : mpcs) {
            deleteExpiredMessages(mpc, expiredDownloadedMessagesLimit, expiredNotDownloadedMessagesLimit, expiredSentMessagesLimit, expiredPayloadDeletedMessagesLimit, eArchiveIsActive);
        }
        if (databaseUtil.isPartitionable()) {
            List<DatabasePartition> allPartitionNames = retentionPartitionsService.getAllPartitionNames();
            if (!allPartitionNames.isEmpty()) {
                List<DatabasePartition> expiredPartitionNames = retentionPartitionsService.getExpiredPartitionNames(allPartitionNames);
                List<String> emptyPartitions = getEmptyPartitionNames(expiredPartitionNames.stream().map(DatabasePartition::getPartitionName).collect(toList()));
                for (String partitionName : emptyPartitions) {
                    LOG.debug("Verify partition [{}]", partitionName);
                    // To avoid SQL injection issues, check the partition name used in the next checks, inside native SQL queries
                    if (!partitionName.matches(PARTITION_NAME_REGEXP)) {
                        LOG.error("Partition [{}] has invalid name", partitionName);
                        continue;
                    }

                    LOG.info("Delete empty partition [{}]", partitionName);
                    userMessageDao.dropPartitions(partitionName);
                }
            }
        }
    }


    protected List<String> getEmptyPartitionNames(List<String> expiredPartitionNames) {
        List<String> emptyPartitions = userMessageDao.findEmptyPartitionNames(expiredPartitionNames);
        LOG.debug("There are [{}] empty partitions.", emptyPartitions.size());
        return emptyPartitions;
    }


    public void deleteExpiredMessages(String mpc, Integer expiredDownloadedMessagesLimit, Integer expiredNotDownloadedMessagesLimit, Integer expiredSentMessagesLimit, Integer expiredPayloadDeletedMessagesLimit, boolean eArchiveIsActive) {
        LOG.debug("Deleting expired messages for MPC [{}] using expiredDownloadedMessagesLimit [{}]" +
                " and expiredNotDownloadedMessagesLimit [{}] and expiredSentMessagesLimit [{}] and expiredPayloadDeletedMessagesLimit [{}]",
                mpc, expiredDownloadedMessagesLimit, expiredNotDownloadedMessagesLimit, expiredSentMessagesLimit, expiredPayloadDeletedMessagesLimit);
        deleteExpiredDownloadedMessages(mpc, expiredDownloadedMessagesLimit, eArchiveIsActive);
        deleteExpiredNotDownloadedMessages(mpc, expiredNotDownloadedMessagesLimit, eArchiveIsActive);
        deleteExpiredSentMessages(mpc, expiredSentMessagesLimit, eArchiveIsActive);
        deleteExpiredPayloadDeletedMessages(mpc, expiredPayloadDeletedMessagesLimit, eArchiveIsActive);
    }

    protected void deleteExpiredDownloadedMessages(String mpc, Integer deleteMessagesLimit, boolean eArchiveIsActive) {
        final int messageRetentionMinutes = retentionPModeHelper.getRetentionDownloadedByMpcURI(mpc);
        // If messageRetentionMinutes is equal to -1, the messages will be kept indefinitely and, if 0 and no file system storage was used, they have already been deleted during download operation.
        if (isUnlimitedRetentionActive(messageRetentionMinutes)) {
            LOG.trace("Deletion of downloaded messages is not active (i.e. unlimited retention) for mpc [{}].", mpc);
            return;
        }

        int metadataRetentionOffset = getMetadataRetentionOffset(mpc);
        Date messageRetentionDate = getMessageRetentionDate(messageRetentionMinutes);
        LOG.debug("Deleting expired downloaded messages for MPC [{}] using deleteMessagesLimit [{}], messageRetentionMinutes [{}], metadataRetentionOffset [{}], retention date [{}]",
                mpc, deleteMessagesLimit, messageRetentionMinutes, metadataRetentionOffset, messageRetentionDate);
        List<UserMessageLogDto> messagesToClean = userMessageLogDao.getDownloadedUserMessagesOlderThan(messageRetentionDate,
                mpc, deleteMessagesLimit, eArchiveIsActive);
        if (isDeleteMessageMetadataAndPayload(mpc, metadataRetentionOffset)) {
            deleteMessageMetadataAndPayload(mpc, messagesToClean);
            return;
        }
        deleteMessagePayload(messagesToClean);
    }

    protected void deleteExpiredNotDownloadedMessages(String mpc, Integer deleteMessagesLimit, boolean eArchiveIsActive) {
        final int messageRetentionMinutes = retentionPModeHelper.getRetentionUndownloadedByMpcURI(mpc);
        if (isUnlimitedRetentionActive(messageRetentionMinutes)) { // if -1 the messages will be kept indefinitely and if 0, although it makes no sense, is legal
            LOG.trace("Deletion of not downloaded messages is not active (i.e. unlimited retention) for mpc [{}].", mpc);
            return;
        }

        int metadataRetentionOffset = getMetadataRetentionOffset(mpc);
        LOG.debug("Deleting expired not-downloaded messages for MPC [{}] using deleteMessagesLimit [{}], messageRetentionMinutes [{}], metadataRetentionOffset [{}]",
                mpc, deleteMessagesLimit, messageRetentionMinutes, metadataRetentionOffset);
        Date payloadRetentionLimit = getMessageRetentionDate(messageRetentionMinutes);
        List<UserMessageLogDto> messagesToClean = userMessageLogDao.getUndownloadedUserMessagesOlderThan(payloadRetentionLimit,
                mpc, deleteMessagesLimit, eArchiveIsActive);
        if (isDeleteMessageMetadataAndPayload(mpc, metadataRetentionOffset)) {
            deleteMessageMetadataAndPayload(mpc, messagesToClean);
            return;
        }
        deleteMessagePayload(messagesToClean);
    }

    protected void deleteExpiredSentSuccessMessages(String mpc, Integer deleteMessagesLimit, boolean eArchiveIsActive, int messageRetentionSentSuccessMinutes) {  
        int metadataRetentionOffset = getMetadataRetentionOffset(mpc);

        LOG.debug("Deleting expired sent success messages for MPC [{}] using deleteMessagesLimit [{}], messageRetentionMinutes [{}], metadataRetentionOffset [{}]",
                mpc, deleteMessagesLimit, messageRetentionSentSuccessMinutes, metadataRetentionOffset);
        Date messageRetentionDate = getMessageRetentionDate(messageRetentionSentSuccessMinutes);
        if (isDeleteMessageMetadataAndPayload(mpc, metadataRetentionOffset)) {
            List<UserMessageLogDto> messagesToClean = userMessageLogDao.getSentSuccessUserMessagesOlderThan(messageRetentionDate,
                    mpc, deleteMessagesLimit, eArchiveIsActive);
            deleteMessageMetadataAndPayload(mpc, messagesToClean);
            return;
        }

        List<UserMessageLogDto> messagesToClean = userMessageLogDao.getSentSuccessUserMessagesOlderThan(messageRetentionDate,
                mpc, deleteMessagesLimit, eArchiveIsActive);
        deleteMessagePayload(messagesToClean);
    }

    private static boolean isUnlimitedRetentionActive(int messageRetentionMinutes) {
        // if -1 the messages will be kept indefinitely
        return messageRetentionMinutes < 0;
    }

    private boolean isDeleteMessageMetadataAndPayload(String mpc, int metadataRetentionOffset) {
        return retentionPModeHelper.isDeleteMessageMetadataByMpcURI(mpc) && metadataRetentionOffset == 0;
    }

    private static Date getMessageRetentionDate(int messageRetentionMinutes) {
        return DateUtils.addMinutes(new Date(), messageRetentionMinutes * -1);
    }

    private int getMetadataRetentionOffset(String mpc) {
        return retentionPModeHelper.getMetadataRetentionOffsetByMpcURI(mpc);
    }

    protected void deleteExpiredSentFailureMessages(String mpc, Integer deleteMessagesLimit, boolean eArchiveIsActive, int messageRetentionSentFailureMinutes) {

        int metadataRetentionOffset = getMetadataRetentionOffset(mpc);

        LOG.debug("Deleting expired sent failure messages for MPC [{}] using deleteMessagesLimit [{}], messageRetentionMinutes [{}], metadataRetentionOffset [{}]",
                mpc, deleteMessagesLimit, messageRetentionSentFailureMinutes, metadataRetentionOffset);
        Date messageRetentionDate = getMessageRetentionDate(messageRetentionSentFailureMinutes);
        if (isDeleteMessageMetadataAndPayload(mpc, metadataRetentionOffset)) {
            List<UserMessageLogDto> messagesToClean = userMessageLogDao.getSentFailureUserMessagesOlderThan(messageRetentionDate,
                    mpc, deleteMessagesLimit, eArchiveIsActive);
            deleteMessageMetadataAndPayload(mpc, messagesToClean);
            return;
        }

        List<UserMessageLogDto> messagesToClean = userMessageLogDao.getSentFailureUserMessagesOlderThan(messageRetentionDate,
                mpc, deleteMessagesLimit, eArchiveIsActive);
        deleteMessagePayload(messagesToClean);
    }

      protected void deleteExpiredSentMessages(String mpc, Integer deleteMessagesLimit, boolean eArchiveIsActive) {
          final int messageRetentionSentSuccessMinutes = retentionPModeHelper.getRetentionSentSuccessByMpcURI(mpc);
          final int messageRetentionSentFailureMinutes = retentionPModeHelper.getRetentionSentFailureByMpcURI(mpc);
          final int messageRetentionMinutes = retentionPModeHelper.getRetentionSentByMpcURI(mpc);

          if (messageRetentionSentSuccessMinutes > -1) {
              LOG.debug("Retention of sent success messages is active and set to [{}] minutes for mpc [{}].", messageRetentionSentSuccessMinutes, mpc);
              deleteExpiredSentSuccessMessages(mpc, deleteMessagesLimit, eArchiveIsActive, messageRetentionSentSuccessMinutes);
          }
          if (messageRetentionSentFailureMinutes > -1) {
              LOG.debug("Retention of sent failure messages is active and set to [{}] minutes for mpc [{}].", messageRetentionSentFailureMinutes, mpc);
              deleteExpiredSentFailureMessages(mpc, deleteMessagesLimit, eArchiveIsActive, messageRetentionSentFailureMinutes);
          }

          if ((messageRetentionSentSuccessMinutes > -1 || messageRetentionSentFailureMinutes > -1) && messageRetentionMinutes >-1) {
              LOG.debug("Excluding the retention of sent messages for mpc [{}]. The retention_sent_success or retention_sent_failure was active and the deletion of expired sent messages were performed based on those values.", mpc);
              return;
          }
          performRetentionOfSentMessages(mpc, deleteMessagesLimit, eArchiveIsActive);
      }

    private void performRetentionOfSentMessages(String mpc, Integer deleteMessagesLimit, boolean eArchiveIsActive) {
        final int messageRetentionMinutes = retentionPModeHelper.getRetentionSentByMpcURI(mpc);

        if (isUnlimitedRetentionActive(messageRetentionMinutes)) {
            LOG.trace("Deletion of sent messages is not active (i.e. unlimited retention) for mpc [{}]", mpc);
            return;
        }

        int metadataRetentionOffset = getMetadataRetentionOffset(mpc);
        LOG.debug("Deleting expired sent messages for MPC [{}] using deleteMessagesLimit [{}], messageRetentionMinutes [{}], metadataRetentionOffset [{}]",
                mpc, deleteMessagesLimit, messageRetentionMinutes, metadataRetentionOffset);
        Date messageRetentionDate = getMessageRetentionDate(messageRetentionMinutes);
        if (isDeleteMessageMetadataAndPayload(mpc, metadataRetentionOffset)) {
            List<UserMessageLogDto> messagesToClean = userMessageLogDao.getSentUserMessagesOlderThan(messageRetentionDate,
                    mpc, deleteMessagesLimit, eArchiveIsActive);
            deleteMessageMetadataAndPayload(mpc, messagesToClean);
            return;
        }
        List<UserMessageLogDto> messagesToClean = userMessageLogDao.getSentUserMessagesOlderThan(messageRetentionDate,
                mpc, deleteMessagesLimit, eArchiveIsActive);
        deleteMessagePayload(messagesToClean);
    }

    protected void deleteExpiredPayloadDeletedMessages(String mpc, Integer deleteMessagesLimit, boolean eArchiveIsActive) {
        final boolean isDeleteMessageMetadata = retentionPModeHelper.isDeleteMessageMetadataByMpcURI(mpc);
        if (!isDeleteMessageMetadata || deleteMessagesLimit < 0) { // only delete of entire messages if delete metadata is true
            LOG.trace("Retention of payload deleted messages is not active for mpc [{}]", mpc);
            return;
        }

        int metadataRetentionOffset = getMetadataRetentionOffset(mpc);
        LOG.debug("Deleting expired deleted messages for MPC [{}] using deleteMessagesLimit [{}], metadataRetentionOffset [{}]",
                mpc, deleteMessagesLimit, metadataRetentionOffset);
        Date messageRetentionDate = DateUtils.addMinutes(new Date(), 1 - metadataRetentionOffset);  // give 1 minute for the previous state
        final List<UserMessageLogDto> messagesToClean = userMessageLogDao.getDeletedUserMessagesOlderThan(messageRetentionDate,
                mpc, deleteMessagesLimit, eArchiveIsActive);
        deleteMessageMetadataAndPayload(mpc, messagesToClean);
    }

    private void deleteMessagePayload(List<UserMessageLogDto> messagesToClean) {
        if (CollectionUtils.isEmpty(messagesToClean)) {
            LOG.debug("Found 0 message payloads to delete");
            return;
        }
        final int deleted = messagesToClean.size();
        LOG.debug("Attempting to delete the payloads of [{}] messages", deleted);

        deletionService.clearPayloadData(messagesToClean);
        List<UserMessageDeletionDto> userMessageDeletionDtos = messagesToClean.stream()
                .map(userMessageLogDto -> new UserMessageDeletionDto(userMessageLogDto, ONLY_PAYLOAD))
                .collect(toList());
        backendNotificationService.notifyMessageDeleted(userMessageDeletionDtos);
        LOG.debug("Deleted the payloads of [{}] messages ", deleted);
    }

    private void deleteMessageMetadataAndPayload(String mpc, List<UserMessageLogDto> messagesToClean) {
        if (CollectionUtils.isEmpty(messagesToClean)) {
            LOG.debug("Found 0 messages to delete using mpc [{}]", mpc);
            return;
        }
        final int deleted = messagesToClean.size();
        LOG.debug("Attempting to delete [{}] messages using mpc [{}]", deleted, mpc);
        deleteMessages(messagesToClean, mpc);
        LOG.debug("Deleted [{}] messages using mpc [{}]", deleted, mpc);
    }

    public void deleteMessages(List<UserMessageLogDto> userMessageLogs, String mpc) {
        final boolean isDeleteMessageMetadata = retentionPModeHelper.isDeleteMessageMetadataByMpcURI(mpc);
        LOG.trace("isDeleteMessageMetadata [{}]", isDeleteMessageMetadata);
        if (isDeleteMessageMetadata) { // delete in batch
            final int maxBatch = retentionPModeHelper.getRetentionMaxBatchByMpcURI(mpc, domibusPropertyProvider.getIntegerProperty(DOMIBUS_RETENTION_WORKER_MESSAGE_RETENTION_BATCH_DELETE));
            LOG.debug("Bulk delete messages, maxBatch [{}]", maxBatch);
            deleteMessages(userMessageLogs, maxBatch);
            return;
        }
        // schedule delete one by one
        LOG.debug("Schedule delete messages one by one");
        scheduleDeleteMessagesByMessageLog(userMessageLogs);
    }

    public void scheduleDeleteMessagesByMessageLog(List<UserMessageLogDto> userMessageLogDtos) {
        if (CollectionUtils.isEmpty(userMessageLogDtos)) {
            LOG.debug(NO_MESSAGE_TO_BE_SCHEDULED_FOR_DELETION);
            return;
        }

        LOG.debug("Scheduling delete messages [{}]", userMessageLogDtos);
        userMessageLogDtos.forEach(messageLogDto -> {
            JmsMessage message = JMSMessageBuilder.create()
                    .property(DELETE_TYPE, MessageDeleteType.SINGLE.name())
                    .property(MESSAGE_ID, messageLogDto.getMessageId())

                    .property(MSH_ROLE, Optional.ofNullable(messageLogDto.getMshRole()).map(MSHRole::name).orElse(null)) // role might not be set!!!!
                    .property(FINAL_RECIPIENT, messageLogDto.getProperties().get(FINAL_RECIPIENT))
                    .property(ORIGINAL_SENDER, messageLogDto.getProperties().get(ORIGINAL_SENDER))
                    .build();
            jmsManager.sendMessageToQueue(message, retentionMessageQueue);
        });
    }

    public void scheduleDeleteMessages(List<UserMessage> userMessages) {
        if (CollectionUtils.isEmpty(userMessages)) {
            LOG.debug(NO_MESSAGE_TO_BE_SCHEDULED_FOR_DELETION);
            return;
        }

        LOG.debug("Scheduling delete messages [{}]", userMessages);
        userMessages.forEach(userMessage -> {
            Map<String, String> properties = userMessageServiceHelper.getProperties(userMessage);

            JmsMessage message = JMSMessageBuilder.create()
                    .property(DELETE_TYPE, MessageDeleteType.SINGLE.name())
                    .property(MESSAGE_ID, userMessage.getMessageId())
                    .property(MSH_ROLE, userMessage.getMshRole().getRole().name())
                    .property(FINAL_RECIPIENT, properties.get(FINAL_RECIPIENT))
                    .property(ORIGINAL_SENDER, properties.get(ORIGINAL_SENDER))
                    .build();
            jmsManager.sendMessageToQueue(message, retentionMessageQueue);
        });
    }

    public void deletePayloadOnSendSuccess(UserMessage userMessage, UserMessageLog userMessageLog) {
        if (shouldDeletePayloadOnSendSuccess()) {
            LOG.trace("Message payload cleared on send success.");
            deletePayload(userMessage, userMessageLog);
            return;
        }
        LOG.trace("Message payload not cleared on send success");
    }

    public void deletePayloadOnSendFailure(UserMessage userMessage, UserMessageLog userMessageLog) {
        if (shouldDeletePayloadOnSendFailure(userMessage)) {
            LOG.trace("Message payload cleared on send failure.");
            deletePayload(userMessage, userMessageLog);
            return;
        }
        LOG.trace("Message payload not cleared on send failure");
    }

    protected void deletePayload(UserMessage userMessage, UserMessageLog userMessageLog) {
        partInfoService.clearPayloadData(userMessage.getEntityId());
        userMessageLog.setDeleted(new Date());
    }

    protected boolean shouldDeletePayloadOnSendSuccess() {
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_SEND_MESSAGE_SUCCESS_DELETE_PAYLOAD);
    }

    protected boolean shouldDeletePayloadOnSendFailure(UserMessage userMessage) {
        if (userMessage.isMessageFragment()) {
            return true;
        }
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_SEND_MESSAGE_FAILURE_DELETE_PAYLOAD);
    }


    public void deleteMessages(List<UserMessageLogDto> userMessageLogs, int maxBatch) {
        if (CollectionUtils.isEmpty(userMessageLogs)) {
            LOG.debug(NO_MESSAGE_TO_BE_SCHEDULED_FOR_DELETION);
            return;
        }

        List<UserMessageLogDto> userMessageLogsToDelete = new ArrayList<>(userMessageLogs);

        while (CollectionUtils.isNotEmpty(userMessageLogsToDelete)) {
            LOG.debug("messageIds size is [{}]", userMessageLogsToDelete.size());
            int currentBatch = userMessageLogsToDelete.size();
            if (currentBatch > maxBatch) {
                LOG.debug("currentBatch [{}] is higher than maxBatch [{}]", currentBatch, maxBatch);
                currentBatch = maxBatch;
            }
            List<UserMessageLogDto> userMessageLogsBatch = userMessageLogsToDelete.stream().limit(currentBatch).collect(toList());
            userMessageLogsToDelete.removeAll(userMessageLogsBatch);
            LOG.debug("After removal messageIds size is [{}]", userMessageLogsToDelete.size());
            deletionService.deleteMessages(userMessageLogsBatch);
        }
    }

}
