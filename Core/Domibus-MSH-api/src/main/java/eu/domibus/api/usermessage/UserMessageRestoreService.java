package eu.domibus.api.usermessage;

import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.UserMessageLog;
import org.quartz.SchedulerException;
import java.util.Map;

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
     * Resend a message in the status SEND_FAILURE, or skip otherwise. Delete the message from messagesToSend table.
     * @param entityId message entity Id of the message
     * @return true if the message was restored
     */
    boolean restoreAndDeleteFromMessagesToSend(Long entityId);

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
     * @param failedStartDate date and time from which to restore failed messages
     * @param failedEndDate   date and time until which to restore failed messages
     * @param fromPartyId     from party id of failed messages
     * @param toPartyId       to party id of failed messages
     * @param processingType  processing type of failed messages
     * @param finalRecipient  final recipient of failed message
     * @param originalUser    original user of failed message
     * @return details about the messages marked for resend/restore and job triggering
     */
    RestoreFailedMessagesResponse restoreFailedMessagesDuringPeriod(String failedStartDate, String failedEndDate,
                                                                    String fromPartyId, String toPartyId, String processingType,
                                                                    String finalRecipient, String originalUser);

    /**
     * Restore all failed messages with the given filter and message type with the help of the MessageResendJob
     *
     * @param filters       filter parameters
     * @param messageType   message type
     */
    RestoreFailedMessagesResponse restoreFailedMessagesWithJob(Map<String, Object> filters, MessageType messageType);
}
