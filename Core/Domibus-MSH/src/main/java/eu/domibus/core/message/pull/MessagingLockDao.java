package eu.domibus.core.message.pull;

import java.util.Date;
import java.util.List;

/**
 * @author Thomas Dussart
 * @since 3.3.4
 */

public interface MessagingLockDao {

    PullMessageId getNextPullMessageToProcess(String initiator, String mpc);

    MessagingLock getLock(String messageId);

    void save(MessagingLock messagingLock);

    void delete(String messageId);

    void delete(MessagingLock messagingLock);

    MessagingLock findMessagingLockForMessageId(String messageId);

    List<MessagingLock> findStaledMessages(int maxCount);

    List<MessagingLock> findDeletedMessages(int maxCount);

    List<MessagingLock> findWaitingForReceipt(Date olderThan, int maxCount);

}
