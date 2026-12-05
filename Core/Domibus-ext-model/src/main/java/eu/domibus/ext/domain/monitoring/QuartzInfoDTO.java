package eu.domibus.ext.domain.monitoring;

import org.apache.commons.lang3.builder.ToStringBuilder;

import java.util.List;

/**
 * DTO class that stores Quartz Monitoring Service details
 *
 * @author Soumya Chandran (azhikso)
 * @since 4.2
 */
public class QuartzInfoDTO extends ServiceInfoDTO {

    private static final long serialVersionUID = 1L;

    /**
     * Quartz scheduler instances and their statuses
     */
    protected List<QuartzSchedulerDetailsDTO> quartzSchedulers;

    public List<QuartzSchedulerDetailsDTO> getQuartzSchedulers() {
        return quartzSchedulers;
    }

    public void setQuartzSchedulers(List<QuartzSchedulerDetailsDTO> quartzSchedulers) {
        this.quartzSchedulers = quartzSchedulers;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("quartzSchedulers", quartzSchedulers)
                .append("name", name)
                .append("status", status)
                .toString();
    }
}
