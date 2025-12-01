package eu.domibus.api.usermessage;

import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.UserMessageLog;
import org.quartz.SchedulerException;

import java.util.HashMap;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * @author Soumya
 * @since 4.2.2
 */
public interface UserMessageRestoreService {

    /**
     * Resend a message in the status SEND_FAILURE
     * @param messageId message Id of the message
     */
    void restoreFailedMessage(String messageId);

    /**
     * Resend a message in the status SEND_FAILURE
     * @param userMessageLog the message to be restored
     */
    void restoreFailedMessage(UserMessageLog userMessageLog);

    /**
     * Resend a message in the status SEND_FAILURE, SEND_ENQUEUED or WAITING_FOR_RETRY
     *
     * @param messageId message Id of the message
     */
    void resendEnqueuedFailedOrWaitingMessage(final String messageId);

    /**
     * @param failedStartDate date and time (in ID PK format) from which to restore failed messages
     * @param failedEndDate   date and time (in ID PK format) until which to restore failed messages
     * @param finalRecipient  final recipient of failed message
     * @param originalUser    original user of failed message
     * @return the failed messages in the given period and with the given final recipient and original user
     * that were successfully restored
     */
    List<String> restoreFailedMessagesDuringPeriod(Long failedStartDate, Long failedEndDate, String finalRecipient, String originalUser);

    /**
     * Restore all failed messages with the given ids directly
     *
     * @param messageIds list of message Ids to restore
     */
    void restoreFailedMessages(List<String> messageIds) throws SchedulerException;

    /**
     * Find all failed messages and do the restore operation
     *
     * @param shouldStop if returns true, stop restoring messages
     */
    void findAndRestoreFailedMessages(BooleanSupplier shouldStop);

    /**
     * Restore all failed messages with the given filter and message type with the help of the MessageResendJob
     *
     * @param filters       filter parameters
     * @param messageType   message type
     */
    String restoreFailedMessagesWithJob(HashMap<String, Object> filters, MessageType messageType) throws SchedulerException;
}
