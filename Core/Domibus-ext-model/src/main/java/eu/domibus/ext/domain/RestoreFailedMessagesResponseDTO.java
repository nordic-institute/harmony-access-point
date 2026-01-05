package eu.domibus.ext.domain;

/**
 * Response for operations that enqueue failed messages for resend and trigger the resend job.
 *
 * @author Breaz Ionut
 * @since 5.2
 */
public class RestoreFailedMessagesResponseDTO {
    /** Human friendly status message */
    private String message;

    /** Number of messages considered for enqueueing (after applying max limit) */
    private int totalMessagesToResend;

    /** Number of messages successfully marked (enqueued) for resend */
    private int markedCount;

    /** Number of messages that failed to be enqueued (possibly already enqueued) */
    private int failedCount;

    /** True if more messages matched than allowed by the configured maximum */
    private boolean moreThanMax;

    /** The configured maximum number of messages that can be enqueued in a single request */
    private int maxLimit;

    /** Whether the Quartz resend job was triggered as part of this request */
    private boolean jobTriggered;


    public RestoreFailedMessagesResponseDTO() {
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public int getTotalMessagesToResend() {
        return totalMessagesToResend;
    }

    public void setTotalMessagesToResend(int totalMessagesToResend) {
        this.totalMessagesToResend = totalMessagesToResend;
    }

    public int getMarkedCount() {
        return markedCount;
    }

    public void setMarkedCount(int markedCount) {
        this.markedCount = markedCount;
    }

    public int getFailedCount() {
        return failedCount;
    }

    public void setFailedCount(int failedCount) {
        this.failedCount = failedCount;
    }

    public boolean isMoreThanMax() {
        return moreThanMax;
    }

    public void setMoreThanMax(boolean moreThanMax) {
        this.moreThanMax = moreThanMax;
    }

    public int getMaxLimit() {
        return maxLimit;
    }

    public void setMaxLimit(int maxLimit) {
        this.maxLimit = maxLimit;
    }

    public boolean isJobTriggered() {
        return jobTriggered;
    }

    public void setJobTriggered(boolean jobTriggered) {
        this.jobTriggered = jobTriggered;
    }
}
