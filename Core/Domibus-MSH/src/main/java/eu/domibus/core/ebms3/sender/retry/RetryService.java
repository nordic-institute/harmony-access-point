package eu.domibus.core.ebms3.sender.retry;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * @author Cosmin Baciu
 * @since 4.1
 */
public interface RetryService {

    boolean enqueueMessage(long messageEntityId);

    List<Long> getMessagesNotAlreadyScheduled();

    void resetWaitingForReceiptPullMessages(BooleanSupplier shouldStop);

    void bulkExpirePullMessages(BooleanSupplier shouldStop);

    void bulkDeletePullMessages(BooleanSupplier shouldStop);
}
