package eu.domibus.ext.domain.monitoring;

import org.apache.commons.lang3.builder.ToStringBuilder;

import java.io.Serializable;
import java.util.List;

/**
 * @author Breaz Ionut
 * @since 5.2
*/

public class QuartzSchedulerDetailsDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    protected String domainName;
    protected String schedulerName;
    protected SchedulerStatusDTO status;

    /**
     * Quartz Trigger details for this scheduler
     */
    protected List<QuartzTriggerDetailsDTO> quartzTriggers;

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

    public List<QuartzTriggerDetailsDTO> getQuartzTriggers() {
        return quartzTriggers;
    }

    public void setQuartzTriggers(List<QuartzTriggerDetailsDTO> quartzTriggers) {
        this.quartzTriggers = quartzTriggers;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("domainName", domainName)
                .append("schedulerName", schedulerName)
                .append("status", status)
                .append("quartzTriggers", quartzTriggers)
                .toString();
    }
}
