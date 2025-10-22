package eu.domibus.api.monitoring.domain;

import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.apache.commons.lang3.builder.ToStringBuilder;

import java.util.List;

/**
 * Stores Quartz scheduler monitoring details
 *
 * @author Breaz Ionut
 * @since 5.2
 */
public class QuartzSchedulerDetails {

    /** The domain name; null or "general" for general scheduler */
    protected String domainName;

    protected String schedulerName;

    protected SchedulerStatus status;

    /**
     * Quartz Trigger details for this scheduler
     */
    protected List<QuartzTriggerDetails> quartzTriggerDetails;

    public String getDomainName() {
        return domainName;
    }

    public void setDomainName(String domainName) {
        this.domainName = domainName;
    }

    public String getSchedulerName() {
        return schedulerName;
    }

    public void setSchedulerName(String schedulerName) {
        this.schedulerName = schedulerName;
    }

    public SchedulerStatus getStatus() {
        return status;
    }

    public void setStatus(SchedulerStatus status) {
        this.status = status;
    }

    public List<QuartzTriggerDetails> getQuartzTriggerDetails() {
        return quartzTriggerDetails;
    }

    public void setQuartzTriggerDetails(List<QuartzTriggerDetails> quartzTriggerDetails) {
        this.quartzTriggerDetails = quartzTriggerDetails;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        QuartzSchedulerDetails that = (QuartzSchedulerDetails) o;
        return new EqualsBuilder()
                .append(domainName, that.domainName)
                .append(schedulerName, that.schedulerName)
                .append(status, that.status)
                .append(quartzTriggerDetails, that.quartzTriggerDetails)
                .isEquals();
    }

    @Override
    public int hashCode() {
        return new HashCodeBuilder(17, 37)
                .append(domainName)
                .append(schedulerName)
                .append(status)
                .append(quartzTriggerDetails)
                .toHashCode();
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("domainName", domainName)
                .append("schedulerName", schedulerName)
                .append("status", status)
                .append("quartzTriggerDetails", quartzTriggerDetails)
                .toString();
    }
}
