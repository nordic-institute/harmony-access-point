package eu.domibus.ext.domain.monitoring;

import org.apache.commons.lang3.builder.ToStringBuilder;

import java.io.Serializable;

/**
 * @author Breaz Ionut
 * @since 5.2
*/

public class QuartzSchedulerDetailsDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    protected String domainName;
    protected String schedulerName;
    protected SchedulerStatusDTO status;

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

    public SchedulerStatusDTO getStatus() {
        return status;
    }

    public void setStatus(SchedulerStatusDTO status) {
        this.status = status;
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
