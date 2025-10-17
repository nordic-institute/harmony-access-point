package eu.domibus.api.monitoring.domain;

import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.apache.commons.lang3.builder.ToStringBuilder;

/**
 * Stores per-scheduler monitoring details for Quartz
 */
public class QuartzSchedulerDetails {

    /** The domain name; null or "general" for general scheduler */
    protected String domainName;

    /** The scheduler name or identifier */
    protected String schedulerName;

    /** Scheduler status */
    protected SchedulerStatus status;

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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        QuartzSchedulerDetails that = (QuartzSchedulerDetails) o;
        return new EqualsBuilder()
                .append(domainName, that.domainName)
                .append(schedulerName, that.schedulerName)
                .append(status, that.status)
                .isEquals();
    }

    @Override
    public int hashCode() {
        return new HashCodeBuilder(17, 37)
                .append(domainName)
                .append(schedulerName)
                .append(status)
                .toHashCode();
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("domainName", domainName)
                .append("schedulerName", schedulerName)
                .append("status", status)
                .toString();
    }
}
