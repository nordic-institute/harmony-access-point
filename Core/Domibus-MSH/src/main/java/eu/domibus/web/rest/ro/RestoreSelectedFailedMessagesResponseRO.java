package eu.domibus.web.rest.ro;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Breaz Ionut
 * @since 5.2
 */
public class RestoreSelectedFailedMessagesResponseRO {

    private int totalSelected;
    private final List<String> restoredMessageIds = new ArrayList<>();
    private final List<String> failedMessageIds = new ArrayList<>();
    private final Map<String, String> failureReasons = new HashMap<>();

    public RestoreSelectedFailedMessagesResponseRO() {
    }

    public int getTotalSelected() {
        return totalSelected;
    }

    public void setTotalSelected(int totalSelected) {
        this.totalSelected = totalSelected;
    }

    public int getRestoredCount() {
        return restoredMessageIds.size();
    }

    public int getFailedCount() {
        return failedMessageIds.size();
    }

    public List<String> getRestoredMessageIds() {
        return restoredMessageIds;
    }

    public List<String> getFailedMessageIds() {
        return failedMessageIds;
    }

    public Map<String, String> getFailureReasons() {
        return failureReasons;
    }

    public void addRestoredMessageId(String messageId) {
        if (messageId != null) {
            restoredMessageIds.add(messageId);
        }
    }

    public void addFailedMessage(String messageId, String reason) {
        if (messageId != null) {
            failedMessageIds.add(messageId);
            if (reason != null) {
                failureReasons.put(messageId, reason);
            }
        }
    }
}
